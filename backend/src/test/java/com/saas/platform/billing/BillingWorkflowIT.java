package com.saas.platform.billing;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.account.Membership;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static com.saas.platform.integration.TestUtils.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BillingWorkflowIT extends AbstractIntegrationTest {
    @Test
    void signedInvoicePaidWebhookCreatesInvoiceActivatesSubscriptionAndIsIdempotent() throws Exception {
        Membership owner = testDataFactory.owner("billing-workspace");
        Subscription subscription = testDataFactory.subscription(owner, SubscriptionStatus.PAST_DUE);
        owner.getTenant().setStripeCustomerId(subscription.getStripeCustomerId());

        String payload = """
                {
                  "id": "evt_invoice_paid_1",
                  "object": "event",
                  "type": "invoice.paid",
                  "data": {
                    "object": {
                      "id": "in_paid_1",
                      "customer": "%s",
                      "subscription": "%s",
                      "number": "INV-0001",
                      "amount_due": 2500,
                      "amount_paid": 2500,
                      "tax": 200,
                      "currency": "usd",
                      "status": "paid",
                      "hosted_invoice_url": "https://stripe.test/invoices/in_paid_1",
                      "invoice_pdf": "https://stripe.test/invoices/in_paid_1.pdf",
                      "payment_settings": {"payment_method_types": ["card"]},
                      "status_transitions": {"paid_at": %d}
                    }
                  }
                }
                """.formatted(subscription.getStripeCustomerId(), subscription.getStripeSubscriptionId(), Instant.now().getEpochSecond());

        String signature = stripeSignature(payload);
        mockMvc.perform(post("/api/webhooks/stripe")
                        .header("Stripe-Signature", signature)
                        .contentType("application/json")
                        .content(payload))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/webhooks/stripe")
                        .header("Stripe-Signature", signature)
                        .contentType("application/json")
                        .content(payload))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject("select count(*) from processed_events where event_id = 'evt_invoice_paid_1'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("select count(*) from invoices where stripe_invoice_id = 'in_paid_1'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("select status from subscriptions where stripe_subscription_id = ?", String.class, subscription.getStripeSubscriptionId()))
                .isEqualTo("ACTIVE");

        mockMvc.perform(bearer(get("/api/billing/invoices?sortBy=amountDue&sortDir=desc"), testJwtFactory.workspaceToken(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].invoiceNumber").value("INV-0001"))
                .andExpect(jsonPath("$.content[0].tax").value(200))
                .andExpect(jsonPath("$.content[0].paymentMethod").value("card"));
    }

    @Test
    void invalidWebhookSignatureIsRejectedBeforeProcessing() throws Exception {
        mockMvc.perform(post("/api/webhooks/stripe")
                        .header("Stripe-Signature", "t=123,v1=bad")
                        .contentType("application/json")
                        .content("{\"id\":\"evt_bad\",\"type\":\"invoice.paid\",\"data\":{\"object\":{}}}"))
                .andExpect(status().isBadRequest());

        assertThat(jdbcTemplate.queryForObject("select count(*) from processed_events", Integer.class)).isZero();
    }

    private static String stripeSignature(String payload) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("whsec_test_secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signedPayload = timestamp + "." + payload;
        String digest = HexFormat.of().formatHex(mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8)));
        return "t=" + timestamp + ",v1=" + digest;
    }
}
