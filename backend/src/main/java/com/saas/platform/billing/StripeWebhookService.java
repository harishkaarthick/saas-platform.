package com.saas.platform.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saas.platform.outbox.OutboxEvent;
import com.saas.platform.outbox.OutboxRepository;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * Part 2 - Complete Stripe Webhooks.
 * One handler method per supported event type. Every handler is defensive
 * about missing/partial JSON (Stripe payloads vary by API version and by which
 * fields were expanded) and delegates state changes to
 * {@link SubscriptionLifecycleService} rather than mutating status directly.
 *
 * Transactionality + idempotency + signature verification + retry-safety live
 * in {@link StripeWebhookController}, which calls into this class only after
 * those checks pass. Each public method here is additionally safe to call
 * more than once for the same event (idempotent upserts), which matters
 * because Stripe redelivers events on timeout/5xx even though the controller
 * already de-dupes by event id.
 */
@Service
public class StripeWebhookService {
    private static final Logger log = LoggerFactory.getLogger(StripeWebhookService.class);

    private final TenantRepository tenantRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final InvoiceSyncService invoiceSyncService;
    private final SubscriptionLifecycleService lifecycleService;
    private final BillingNotificationService billingNotificationService;
    private final UsageCalculationService usageCalculationService;
    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public StripeWebhookService(TenantRepository tenantRepository,
                                 SubscriptionRepository subscriptionRepository,
                                 PaymentMethodRepository paymentMethodRepository,
                                 InvoiceSyncService invoiceSyncService,
                                 SubscriptionLifecycleService lifecycleService,
                                 BillingNotificationService billingNotificationService,
                                 UsageCalculationService usageCalculationService,
                                 OutboxRepository outboxRepository,
                                 ObjectMapper objectMapper) {
        this.tenantRepository = tenantRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.invoiceSyncService = invoiceSyncService;
        this.lifecycleService = lifecycleService;
        this.billingNotificationService = billingNotificationService;
        this.usageCalculationService = usageCalculationService;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void handle(String eventType, JsonNode dataObject) {
        switch (eventType) {
            case "checkout.session.completed" -> onCheckoutSessionCompleted(dataObject);
            case "customer.subscription.created" -> onSubscriptionUpserted(dataObject, true);
            case "customer.subscription.updated" -> onSubscriptionUpserted(dataObject, false);
            case "customer.subscription.deleted" -> onSubscriptionDeleted(dataObject);
            case "invoice.created" -> onInvoiceSynced(dataObject, false);
            case "invoice.finalized" -> onInvoiceSynced(dataObject, false);
            case "invoice.paid" -> onInvoicePaid(dataObject);
            case "invoice.payment_failed" -> onInvoicePaymentFailed(dataObject);
            case "payment_intent.succeeded" -> onPaymentIntentSucceeded(dataObject);
            case "payment_intent.payment_failed" -> onPaymentIntentFailed(dataObject);
            case "customer.updated" -> onCustomerUpdated(dataObject);
            case "charge.refunded" -> onChargeRefunded(dataObject);
            case "payment_method.attached" -> onPaymentMethodAttached(dataObject);
            case "payment_method.detached" -> onPaymentMethodDetached(dataObject);
            default -> log.debug("Ignoring unhandled Stripe event type {}", eventType);
        }
    }

    // ---- customer.subscription.* ---------------------------------------------------------

    private void onCheckoutSessionCompleted(JsonNode session) {
        String tenantId = text(session, "metadata", "tenantId");
        String customerId = text(session, "customer");
        String subscriptionId = text(session, "subscription");
        if (tenantId == null) {
            log.warn("checkout.session.completed missing metadata.tenantId, cannot attribute session {}", text(session, "id"));
            return;
        }
        tenantRepository.findById(tenantId).ifPresent(tenant -> {
            if (customerId != null && (tenant.getStripeCustomerId() == null || tenant.getStripeCustomerId().isBlank())) {
                tenant.setStripeCustomerId(customerId);
                tenantRepository.save(tenant);
            }
        });
        // The definitive subscription record is created/updated by the immediately-following
        // customer.subscription.created event; this handler just guarantees the tenant<->customer
        // link exists even if that event is delayed or arrives out of order.
        if (subscriptionId != null) {
            log.info("Checkout completed for tenant={} subscription={}", tenantId, subscriptionId);
        }
    }

    private void onSubscriptionUpserted(JsonNode stripeSub, boolean created) {
        String subscriptionId = text(stripeSub, "id");
        String customerId = text(stripeSub, "customer");
        if (subscriptionId == null) return;

        Subscription subscription = subscriptionRepository.findWithLockByStripeSubscriptionId(subscriptionId)
                .orElseGet(Subscription::new);

        if (subscription.getId() == null) {
            Tenant tenant = resolveTenantForCustomer(customerId, stripeSub);
            if (tenant == null) {
                log.warn("Cannot create subscription {}: no tenant resolved for customer {}", subscriptionId, customerId);
                return;
            }
            subscription.setTenant(tenant);
            subscription.setStripeSubscriptionId(subscriptionId);
        }

        subscription.setStripeCustomerId(customerId);
        String priceInterval = text(stripeSub, "items", "data", 0, "price", "recurring", "interval");
        if (priceInterval != null) {
            subscription.setBillingInterval("year".equalsIgnoreCase(priceInterval) ? "YEARLY" : "MONTHLY");
        }
        String planNickname = firstNonNull(
                text(stripeSub, "items", "data", 0, "price", "nickname"),
                text(stripeSub, "items", "data", 0, "price", "id"));
        if (planNickname != null) subscription.setPlan(planNickname);

        Long periodStart = epoch(stripeSub, "current_period_start");
        Long periodEnd = epoch(stripeSub, "current_period_end");
        if (periodStart != null) subscription.setCurrentPeriodStart(Instant.ofEpochSecond(periodStart));
        if (periodEnd != null) subscription.setCurrentPeriodEnd(Instant.ofEpochSecond(periodEnd));

        Long trialEndEpoch = epoch(stripeSub, "trial_end");
        subscription.setTrialEnd(trialEndEpoch != null ? Instant.ofEpochSecond(trialEndEpoch) : null);

        JsonNode cancelAtPeriodEnd = stripeSub.get("cancel_at_period_end");
        subscription.setCancelAtPeriodEnd(cancelAtPeriodEnd != null && cancelAtPeriodEnd.asBoolean(false));

        SubscriptionStatus mapped = mapStripeStatus(text(stripeSub, "status"));
        lifecycleService.transition(subscription, mapped, created ? "subscription.created" : "subscription.updated");

        subscriptionRepository.save(subscription);
        usageCalculationService.recalculate(subscription.getTenant().getId());
    }

    private void onSubscriptionDeleted(JsonNode stripeSub) {
        String subscriptionId = text(stripeSub, "id");
        if (subscriptionId == null) return;
        subscriptionRepository.findWithLockByStripeSubscriptionId(subscriptionId).ifPresent(subscription -> {
            lifecycleService.transition(subscription, SubscriptionStatus.CANCELED, "subscription.deleted");
            lifecycleService.transition(subscription, SubscriptionStatus.EXPIRED, "subscription.deleted-finalize");
            subscription.setPlan("FREE");
            subscriptionRepository.save(subscription);
            billingNotificationService.subscriptionCancelled(subscription.getTenant(), true);
        });
    }

    // ---- invoice.* -------------------------------------------------------------------------

    private void onInvoiceSynced(JsonNode invoice, boolean notify) {
        invoiceSyncService.syncFromStripeInvoiceJson(invoice).ifPresent(saved -> {
            if (notify) {
                billingNotificationService.invoiceGenerated(saved.getTenant(), saved.getInvoiceNumber(), saved.getAmountDue(), saved.getCurrency());
            }
        });
    }

    private void onInvoicePaid(JsonNode invoice) {
        invoiceSyncService.syncFromStripeInvoiceJson(invoice).ifPresent(saved -> {
            String subscriptionId = text(invoice, "subscription");
            boolean wasRecovering = false;
            if (subscriptionId != null) {
                Optional<Subscription> subOpt = subscriptionRepository.findWithLockByStripeSubscriptionId(subscriptionId);
                if (subOpt.isPresent()) {
                    Subscription sub = subOpt.get();
                    wasRecovering = sub.getStatus() == SubscriptionStatus.PAST_DUE || sub.getStatus() == SubscriptionStatus.UNPAID;
                    lifecycleService.transition(sub, SubscriptionStatus.ACTIVE, "invoice.paid");
                    subscriptionRepository.save(sub);
                }
            }
            billingNotificationService.paymentSucceeded(saved.getTenant(), saved.getAmountPaid(), saved.getCurrency());
            try {
                OutboxEvent event = new OutboxEvent();
                event.setTenantId(saved.getTenant().getId());
                event.setAggregateType("INVOICE");
                event.setAggregateId(saved.getId().toString());
                event.setEventType("invoice.paid");
                event.setPayload(objectMapper.writeValueAsString(java.util.Map.of("event", "invoice.paid", "invoiceId", saved.getId(),
                        "invoiceNumber", saved.getInvoiceNumber() == null ? "" : saved.getInvoiceNumber(),
                        "amountPaid", saved.getAmountPaid(), "currency", saved.getCurrency())));
                outboxRepository.save(event);
            } catch (Exception e) {
                throw new IllegalStateException("Could not store invoice event", e);
            }
            if (wasRecovering) {
                billingNotificationService.paymentRecovered(saved.getTenant());
            }
        });
    }

    private void onInvoicePaymentFailed(JsonNode invoice) {
        invoiceSyncService.syncFromStripeInvoiceJson(invoice).ifPresent(saved -> {
            String subscriptionId = text(invoice, "subscription");
            int attemptCount = (int) longVal(invoice, "attempt_count");
            if (subscriptionId != null) {
                subscriptionRepository.findWithLockByStripeSubscriptionId(subscriptionId).ifPresent(sub -> {
                    // Part 6: first failure -> PAST_DUE (grace period), repeated/final failure -> UNPAID.
                    SubscriptionStatus target = attemptCount >= 4 ? SubscriptionStatus.UNPAID : SubscriptionStatus.PAST_DUE;
                    lifecycleService.transition(sub, target, "invoice.payment_failed attempt=" + attemptCount);
                    subscriptionRepository.save(sub);
                });
            }
            billingNotificationService.paymentFailed(saved.getTenant(), saved.getAmountDue(), saved.getCurrency(), attemptCount);
        });
    }

    // ---- payment_intent.* --------------------------------------------------------------------

    private void onPaymentIntentSucceeded(JsonNode paymentIntent) {
        log.info("payment_intent.succeeded id={} amount={}", text(paymentIntent, "id"), longVal(paymentIntent, "amount"));
    }

    private void onPaymentIntentFailed(JsonNode paymentIntent) {
        log.warn("payment_intent.payment_failed id={} lastError={}", text(paymentIntent, "id"),
                text(paymentIntent, "last_payment_error", "message"));
    }

    // ---- customer.updated / charge.refunded ---------------------------------------------------

    private void onCustomerUpdated(JsonNode customer) {
        String customerId = text(customer, "id");
        String email = text(customer, "email");
        if (customerId == null) return;
        tenantRepository.findAll().stream()
                .filter(t -> customerId.equals(t.getStripeCustomerId()))
                .findFirst()
                .ifPresent(tenant -> {
                    if (email != null && !email.isBlank()) {
                        tenant.setBillingEmail(email);
                        tenantRepository.save(tenant);
                    }
                });
    }

    private void onChargeRefunded(JsonNode charge) {
        String invoiceId = text(charge, "invoice");
        long amountRefunded = longVal(charge, "amount_refunded");
        if (invoiceId == null) {
            log.info("charge.refunded for charge {} with no linked invoice, amount={}", text(charge, "id"), amountRefunded);
            return;
        }
        log.info("Charge refunded for invoice {} amount={}", invoiceId, amountRefunded);
        // Local Invoice status is left as-is (Stripe is authoritative on refunds); the amount is
        // logged for audit. A future invoice.updated/finalized delivery will reconcile amount_paid.
    }

    // ---- payment_method.* ---------------------------------------------------------------------

    private void onPaymentMethodAttached(JsonNode paymentMethod) {
        String pmId = text(paymentMethod, "id");
        String customerId = text(paymentMethod, "customer");
        if (pmId == null || customerId == null) return;
        Tenant tenant = tenantRepository.findAll().stream()
                .filter(t -> customerId.equals(t.getStripeCustomerId()))
                .findFirst().orElse(null);
        if (tenant == null) {
            log.warn("payment_method.attached for unknown customer {}", customerId);
            return;
        }
        PaymentMethodRecord record = paymentMethodRepository.findByStripePaymentMethodId(pmId).orElseGet(PaymentMethodRecord::new);
        record.setTenant(tenant);
        record.setStripePaymentMethodId(pmId);
        record.setBrand(text(paymentMethod, "card", "brand"));
        record.setLast4(text(paymentMethod, "card", "last4"));
        JsonNode expMonth = paymentMethod.path("card").get("exp_month");
        JsonNode expYear = paymentMethod.path("card").get("exp_year");
        if (expMonth != null && !expMonth.isNull()) record.setExpMonth(expMonth.asInt());
        if (expYear != null && !expYear.isNull()) record.setExpYear(expYear.asInt());
        record.setCardHolder(text(paymentMethod, "billing_details", "name"));
        record.setRemovedAt(null);
        paymentMethodRepository.save(record);
    }

    private void onPaymentMethodDetached(JsonNode paymentMethod) {
        String pmId = text(paymentMethod, "id");
        if (pmId == null) return;
        paymentMethodRepository.findByStripePaymentMethodId(pmId).ifPresent(record -> {
            record.setRemovedAt(Instant.now());
            paymentMethodRepository.save(record);
        });
    }

    // ---- helpers -------------------------------------------------------------------------------

    private Tenant resolveTenantForCustomer(String customerId, JsonNode stripeSub) {
        if (customerId != null) {
            Optional<Tenant> byCustomer = tenantRepository.findAll().stream()
                    .filter(t -> customerId.equals(t.getStripeCustomerId()))
                    .findFirst();
            if (byCustomer.isPresent()) return byCustomer.get();
        }
        String tenantId = text(stripeSub, "metadata", "tenantId");
        if (tenantId != null) {
            return tenantRepository.findById(tenantId).orElse(null);
        }
        return null;
    }

    static SubscriptionStatus mapStripeStatus(String stripeStatus) {
        if (stripeStatus == null) return SubscriptionStatus.ACTIVE;
        return switch (stripeStatus) {
            case "trialing" -> SubscriptionStatus.TRIAL;
            case "active" -> SubscriptionStatus.ACTIVE;
            case "past_due" -> SubscriptionStatus.PAST_DUE;
            case "unpaid" -> SubscriptionStatus.UNPAID;
            case "canceled" -> SubscriptionStatus.CANCELED;
            case "incomplete_expired" -> SubscriptionStatus.EXPIRED;
            case "incomplete" -> SubscriptionStatus.TRIAL;
            default -> SubscriptionStatus.ACTIVE;
        };
    }

    private static String firstNonNull(String a, String b) { return a != null ? a : b; }

    /** Walks a mixed path of field names (String) and array indices (Integer) safely. */
    private static String text(JsonNode node, Object... path) {
        JsonNode current = node;
        for (Object p : path) {
            if (current == null || current.isMissingNode() || current.isNull()) return null;
            current = (p instanceof Integer idx) ? current.get(idx) : current.get((String) p);
        }
        return (current == null || current.isNull() || current.isMissingNode()) ? null : current.asText();
    }

    private static Long epoch(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? null : v.asLong();
    }

    private static long longVal(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? 0L : v.asLong();
    }
}
