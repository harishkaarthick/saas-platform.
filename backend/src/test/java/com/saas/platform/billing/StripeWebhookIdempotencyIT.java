package com.saas.platform.billing;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.time.Instant;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class StripeWebhookIdempotencyIT extends AbstractIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("TRUNCATE TABLE processed_events, subscription_audit CASCADE");
    }

    @Test
    void shouldProcessWebhookOnlyOnce_despiteDuplicateDelivery() throws Exception {
        String eventId = "evt_" + UUID.randomUUID();
        String webhookBody = String.format("""
            {
              "id": "%s",
              "object": "event",
              "type": "invoice.payment_succeeded",
              "data": {
                "object": {
                  "id": "in_1234567890",
                  "amount_paid": 2000,
                  "customer": "cus_1234567890",
                  "subscription": "sub_1234567890"
                }
              }
            }
            """, eventId);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Stripe-Signature", stripeSignature(webhookBody));

        HttpEntity<String> request = new HttpEntity<>(webhookBody, headers);

        ResponseEntity<String> response1 = restTemplate.postForEntity(
            "/api/webhooks/stripe", request, String.class);
        ResponseEntity<String> response2 = restTemplate.postForEntity(
            "/api/webhooks/stripe", request, String.class);

        assertThat(response1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response2.getStatusCode()).isEqualTo(HttpStatus.OK);

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Integer eventCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM processed_events WHERE event_id = ?", 
            Integer.class, eventId);
        assertThat(eventCount).isEqualTo(1);
    }

    @Test
    void shouldRejectInvalidSignature() {
        String webhookBody = "{\"id\":\"evt_bad\",\"type\":\"charge.succeeded\"}";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Stripe-Signature", "invalid_signature");

        ResponseEntity<String> response = restTemplate.postForEntity(
            "/api/webhooks/stripe", 
            new HttpEntity<>(webhookBody, headers), 
            String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).contains("Invalid signature");
    }

    @Test
    void shouldHandleConcurrentDuplicateDelivery() throws Exception {
        String eventId = "evt_concurrent_" + UUID.randomUUID();
        String webhookBody = String.format("""
            {"id":"%s","type":"invoice.payment_succeeded","data":{"object":{"id":"in_conc","amount_paid":1000}}}
            """, eventId);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Stripe-Signature", stripeSignature(webhookBody));

        HttpEntity<String> request = new HttpEntity<>(webhookBody, headers);

        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(10);

        for (int i = 0; i < 10; i++) {
            futures.add(executor.submit(() -> 
                restTemplate.postForEntity("/api/webhooks/stripe", request, String.class)));
        }

        for (var future : futures) {
            assertThat(future.get().getStatusCode()).isEqualTo(HttpStatus.OK);
        }

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM processed_events WHERE event_id = ?", 
            Integer.class, eventId);
        assertThat(count).isEqualTo(1);

        executor.shutdown();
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
