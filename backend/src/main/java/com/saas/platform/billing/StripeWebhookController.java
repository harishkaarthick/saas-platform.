package com.saas.platform.billing;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.net.Webhook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import javax.sql.DataSource;
import java.util.Set;

/**
 * Part 2 - Complete Stripe Webhooks.
 *
 * Every request:
 *  1. Verifies the Stripe-Signature header and rejects malformed or invalid signatures.
 *  2. Checks the {@code processed_events} table for the event id (idempotency / replay protection).
 *  3. Runs the actual handling inside a single DB transaction via {@link StripeWebhookService},
 *     so a crash mid-handler can never leave a half-applied subscription/invoice update.
 *  4. Marks the event processed (or failed, with the error recorded) only after the transaction
 *     commits or is intentionally marked FAILED - this is what makes retries safe: if step 3
 *     throws, the event is NOT marked processed, so Stripe's retry will be reattempted in full,
 *     and if it succeeds anywhere, later retries short-circuit at step 2.
 */
@RestController
@RequestMapping("/api/webhooks")
public class StripeWebhookController {
    private static final Logger log = LoggerFactory.getLogger(StripeWebhookController.class);

    // Events acknowledged but intentionally not processed for state changes yet (subscription
    // schedules, tax, etc.) - listed explicitly so "unsupported" is a deliberate decision, not silence.
    private static final Set<String> SUPPORTED_EVENTS = Set.of(
            "checkout.session.completed",
            "customer.subscription.created",
            "customer.subscription.updated",
            "customer.subscription.deleted",
            "invoice.created",
            "invoice.finalized",
            "invoice.paid",
            "invoice.payment_failed",
            "payment_intent.succeeded",
            "payment_intent.payment_failed",
            "customer.updated",
            "charge.refunded",
            "payment_method.attached",
            "payment_method.detached"
    );

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final boolean billingEnabled;
    private final String webhookSecret;
    private final StripeWebhookService webhookService;
    private final TransactionTemplate transactionTemplate;

    public StripeWebhookController(DataSource dataSource,
                                    ObjectMapper objectMapper,
                                    @Value("${stripe.webhook.secret}") String webhookSecret,
                                    @Value("${APP_BILLING_ENABLED:true}") boolean billingEnabled,
                                    StripeWebhookService webhookService,
                                    org.springframework.transaction.PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.objectMapper = objectMapper;
        this.billingEnabled = billingEnabled;
        this.webhookSecret = webhookSecret;
        this.webhookService = webhookService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @PostMapping("/stripe")
    public ResponseEntity<String> handleStripeWebhook(
            @RequestHeader("Stripe-Signature") String signature,
            @RequestBody String payload) {
        if (!billingEnabled) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body("Billing is temporarily unavailable in this demo");
        }

        Event stripeEvent;
        try {
            stripeEvent = Webhook.constructEvent(payload, signature, webhookSecret);
        } catch (SignatureVerificationException e) {
            log.warn("Rejected Stripe webhook: invalid signature");
            return ResponseEntity.badRequest().body("Invalid signature");
        } catch (Exception e) {
            log.warn("Rejected Stripe webhook: malformed payload", e);
            return ResponseEntity.badRequest().body("Malformed payload");
        }

        String eventId = stripeEvent.getId();
        String eventType = stripeEvent.getType();

        // Atomically claim this event id before doing any processing. Using SELECT COUNT(*) first
        // and only INSERTing after the handler ran (the previous implementation) is a TOCTOU race:
        // under concurrent redelivery (Stripe does send duplicate/parallel retries), two requests
        // for the same never-before-seen event id can both pass the SELECT check, both run
        // webhookService.handle() (double-charging side effects: duplicate emails, double
        // subscription transitions, double invoice syncs), and only then race on the INSERT, which
        // silently drops one via ON CONFLICT DO NOTHING - masking that the handler ran twice.
        // event_id is the PRIMARY KEY on processed_events, so this INSERT is atomic: exactly one
        // concurrent caller gets claimed=1, everyone else gets claimed=0 and skips.
        int claimed = jdbcTemplate.update(
                "INSERT INTO processed_events (event_id, event_type, payload, status, error_message) " +
                        "VALUES (?, ?, ?::jsonb, 'PENDING', NULL) ON CONFLICT (event_id) DO NOTHING",
                eventId, eventType, payload);
        if (claimed == 0) {
            log.info("Stripe event {} ({}) already claimed/processed, skipping (retry-safe)", eventId, eventType);
            return ResponseEntity.ok("Already processed");
        }

        if (!SUPPORTED_EVENTS.contains(eventType)) {
            log.debug("Acknowledging unsupported Stripe event type {} without processing", eventType);
            markStatus(eventId, "IGNORED", null);
            return ResponseEntity.ok("Ignored (unsupported event type)");
        }

        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode dataObject = root.path("data").path("object");

            transactionTemplate.executeWithoutResult(status -> webhookService.handle(eventType, dataObject));
            markStatus(eventId, "PROCESSED", null);

            log.info("Processed Stripe webhook {} ({})", eventId, eventType);
            return ResponseEntity.ok("Processed");
        } catch (Exception e) {
            log.error("Failed to process Stripe webhook {} ({}): {}", eventId, eventType, e.getMessage(), e);
            // The claim row must not survive as a FAILED row, because the claim check above is a
            // plain existence check (INSERT ... ON CONFLICT DO NOTHING) with no status awareness:
            // if we left the row behind, Stripe's retry would see "already claimed" and skip
            // reprocessing a failed event forever. So the failure is logged (with the error message,
            // for the audit trail) and then the claim is released by deleting the row, trading a
            // persistent processed_events audit entry for correctness of retries. If a durable
            // failure audit trail is required, replace this with a status-aware claim query instead
            // (claim succeeds when the row doesn't exist OR exists with status='FAILED').
            markStatus(eventId, "FAILED", truncate(e.getMessage(), 2000));
            jdbcTemplate.update("DELETE FROM processed_events WHERE event_id = ? AND status = 'FAILED'", eventId);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Webhook processing failed");
        }
    }

    private void markStatus(String eventId, String status, String error) {
        jdbcTemplate.update(
                "UPDATE processed_events SET status = ?, error_message = ? WHERE event_id = ?",
                status, error, eventId);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
