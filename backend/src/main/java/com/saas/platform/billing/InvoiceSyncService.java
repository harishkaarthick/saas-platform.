package com.saas.platform.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * Part 3 - Invoice Synchronization.
 * Upserts an Invoice row from the raw Stripe invoice JSON found in a webhook
 * payload. Reads defensively (missing/null fields are common across the
 * invoice.created / .finalized / .paid / .payment_failed event family) so a
 * partial payload never throws.
 */
@Service
public class InvoiceSyncService {
    private static final Logger log = LoggerFactory.getLogger(InvoiceSyncService.class);

    private final InvoiceRepository invoiceRepository;
    private final TenantRepository tenantRepository;
    private final SubscriptionRepository subscriptionRepository;

    public InvoiceSyncService(InvoiceRepository invoiceRepository, TenantRepository tenantRepository,
                               SubscriptionRepository subscriptionRepository) {
        this.invoiceRepository = invoiceRepository;
        this.tenantRepository = tenantRepository;
        this.subscriptionRepository = subscriptionRepository;
    }

    @Transactional
    public Optional<Invoice> syncFromStripeInvoiceJson(JsonNode stripeInvoice) {
        String stripeInvoiceId = text(stripeInvoice, "id");
        if (stripeInvoiceId == null) {
            log.warn("Invoice webhook payload missing id, skipping sync");
            return Optional.empty();
        }
        String customerId = text(stripeInvoice, "customer");
        Tenant tenant = resolveTenant(customerId, stripeInvoice);
        if (tenant == null) {
            log.warn("Could not resolve tenant for invoice {} (customer={})", stripeInvoiceId, customerId);
            return Optional.empty();
        }

        Invoice invoice = invoiceRepository.findByStripeInvoiceId(stripeInvoiceId).orElseGet(Invoice::new);
        invoice.setTenant(tenant);
        invoice.setStripeInvoiceId(stripeInvoiceId);
        invoice.setStripeCustomerId(customerId);
        invoice.setInvoiceNumber(text(stripeInvoice, "number"));
        invoice.setAmountDue(longVal(stripeInvoice, "amount_due"));
        invoice.setAmountPaid(longVal(stripeInvoice, "amount_paid"));
        invoice.setTax(longVal(stripeInvoice, "tax"));
        invoice.setCurrency(text(stripeInvoice, "currency") != null ? text(stripeInvoice, "currency") : "usd");
        invoice.setStatus(mapStatus(text(stripeInvoice, "status")));
        invoice.setHostedInvoiceUrl(text(stripeInvoice, "hosted_invoice_url"));
        invoice.setInvoicePdfUrl(text(stripeInvoice, "invoice_pdf"));
        invoice.setPaymentMethodSummary(firstNonNull(
                text(stripeInvoice, "payment_settings", "payment_method_types", 0),
                text(stripeInvoice, "default_payment_method"),
                text(stripeInvoice, "charge")));

        Long dueDateEpoch = epoch(stripeInvoice, "due_date");
        if (dueDateEpoch != null) invoice.setDueDate(Instant.ofEpochSecond(dueDateEpoch));

        Long statusTransitionsPaidAt = epochNested(stripeInvoice, "status_transitions", "paid_at");
        if (statusTransitionsPaidAt != null) invoice.setPaidAt(Instant.ofEpochSecond(statusTransitionsPaidAt));

        String subscriptionId = text(stripeInvoice, "subscription");
        if (subscriptionId != null) {
            subscriptionRepository.findByStripeSubscriptionId(subscriptionId).ifPresent(invoice::setSubscription);
        }

        return Optional.of(invoiceRepository.save(invoice));
    }

    private Tenant resolveTenant(String stripeCustomerId, JsonNode stripeInvoice) {
        if (stripeCustomerId != null) {
            Optional<Tenant> byCustomer = tenantRepository.findByStripeCustomerId(stripeCustomerId);
            if (byCustomer.isPresent()) return byCustomer.get();
        }
        String subscriptionId = text(stripeInvoice, "subscription");
        if (subscriptionId != null) {
            return subscriptionRepository.findByStripeSubscriptionId(subscriptionId)
                    .map(Subscription::getTenant).orElse(null);
        }
        return null;
    }

    private static String mapStatus(String stripeStatus) {
        if (stripeStatus == null) return "DRAFT";
        return switch (stripeStatus) {
            case "draft" -> "DRAFT";
            case "open" -> "OPEN";
            case "paid" -> "PAID";
            case "uncollectible" -> "UNCOLLECTIBLE";
            case "void" -> "VOID";
            default -> stripeStatus.toUpperCase();
        };
    }

    private static String text(JsonNode node, Object... path) {
        JsonNode current = node;
        for (Object p : path) {
            if (current == null || current.isMissingNode() || current.isNull()) return null;
            current = (p instanceof Integer idx) ? current.get(idx) : current.get((String) p);
        }
        return (current == null || current.isNull() || current.isMissingNode()) ? null : current.asText();
    }

    private static String firstNonNull(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) return value;
        }
        return null;
    }

    private static long longVal(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? 0L : v.asLong();
    }

    private static Long epoch(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? null : v.asLong();
    }

    private static Long epochNested(JsonNode node, String parent, String field) {
        JsonNode p = node.get(parent);
        if (p == null || p.isNull()) return null;
        return epoch(p, field);
    }
}
