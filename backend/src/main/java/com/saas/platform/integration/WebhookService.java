package com.saas.platform.integration;

import com.saas.platform.outbox.OutboxEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.*;

@Service
@ConditionalOnProperty(prefix = "app.integrations.webhooks", name = "enabled", havingValue = "true", matchIfMissing = true)
public class WebhookService {
    private final JdbcTemplate jdbc;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final SecureRandom random = new SecureRandom();

    public WebhookService(DataSource source) {
        this.jdbc = new JdbcTemplate(source);
    }

    public List<Endpoint> list(String tenantId) {
        return jdbc.query("SELECT id,name,url,event_types,enabled,created_at FROM webhook_endpoints WHERE tenant_id=? ORDER BY created_at DESC",
                (rs, row) -> new Endpoint(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("url"),
                        Arrays.asList((String[]) rs.getArray("event_types").getArray()), rs.getBoolean("enabled"), rs.getTimestamp("created_at").toInstant()), tenantId);
    }

    @Transactional
    public Created create(String tenantId, EndpointRequest input) {
        validate(input);
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UUID id = UUID.randomUUID();
        String eventSlots = slots(input.eventTypes().size());
        List<Object> args = new ArrayList<>(List.of(id, tenantId, input.name().trim(), input.url().trim(), secret));
        args.addAll(input.eventTypes()); args.add(input.enabled());
        jdbc.update("INSERT INTO webhook_endpoints(id,tenant_id,name,url,secret,event_types,enabled) VALUES(?,?,?,?,?,ARRAY[" + eventSlots + "]::text[],?)",
                args.toArray());
        return new Created(id, secret);
    }

    @Transactional
    public void update(String tenantId, UUID id, EndpointRequest input) {
        validate(input);
        String eventSlots = slots(input.eventTypes().size());
        List<Object> args = new ArrayList<>(List.of(input.name().trim(), input.url().trim()));
        args.addAll(input.eventTypes()); args.add(input.enabled()); args.add(id); args.add(tenantId);
        int changed = jdbc.update("UPDATE webhook_endpoints SET name=?,url=?,event_types=ARRAY[" + eventSlots + "]::text[],enabled=?,updated_at=NOW() WHERE id=? AND tenant_id=?",
                args.toArray());
        if (changed == 0) throw new NoSuchElementException("Webhook endpoint not found");
    }

    public void delete(String tenantId, UUID id) {
        if (jdbc.update("DELETE FROM webhook_endpoints WHERE id=? AND tenant_id=?", id, tenantId) == 0)
            throw new NoSuchElementException("Webhook endpoint not found");
    }

    @Transactional
    public void enqueue(OutboxEvent event) {
        jdbc.update("""
                INSERT INTO webhook_deliveries(tenant_id,endpoint_id,outbox_event_id,event_type,payload)
                SELECT ?,id,?,?,?::jsonb FROM webhook_endpoints
                WHERE tenant_id=? AND enabled=TRUE AND ? = ANY(event_types)
                ON CONFLICT(endpoint_id,outbox_event_id) DO NOTHING
                """, event.getTenantId(), event.getId(), event.getEventType(), event.getPayload(), event.getTenantId(), event.getEventType());
    }

    @Transactional
    public UUID test(String tenantId, UUID endpointId) {
        UUID eventId = UUID.randomUUID();
        String payload = "{\"event\":\"webhook.test\",\"createdAt\":\"" + Instant.now() + "\"}";
        int inserted = jdbc.update("INSERT INTO webhook_deliveries(tenant_id,endpoint_id,outbox_event_id,event_type,payload) " +
                "SELECT ?,id,?,'webhook.test',?::jsonb FROM webhook_endpoints WHERE id=? AND tenant_id=? AND enabled=TRUE",
                tenantId, eventId, payload, endpointId, tenantId);
        if (inserted == 0) throw new NoSuchElementException("Enabled webhook endpoint not found");
        return eventId;
    }

    public List<Delivery> deliveries(String tenantId, int limit) {
        return jdbc.query("SELECT id,endpoint_id,event_type,status,status_code,response_time_ms,attempt_count,attempted_at,created_at,last_error " +
                        "FROM webhook_deliveries WHERE tenant_id=? ORDER BY created_at DESC LIMIT ?",
                (rs, row) -> new Delivery(rs.getObject("id", UUID.class), rs.getObject("endpoint_id", UUID.class), rs.getString("event_type"),
                        rs.getString("status"), (Integer) rs.getObject("status_code"), (Long) rs.getObject("response_time_ms"),
                        rs.getInt("attempt_count"), rs.getTimestamp("attempted_at") == null ? null : rs.getTimestamp("attempted_at").toInstant(),
                        rs.getTimestamp("created_at").toInstant(), rs.getString("last_error")), tenantId, Math.max(1, Math.min(limit, 200)));
    }

    @Scheduled(fixedDelay = 5000)
    public void deliverDue() {
        List<PendingDelivery> pending = jdbc.query("SELECT d.id,d.tenant_id,d.event_type,d.payload::text,e.url,e.secret FROM webhook_deliveries d " +
                        "JOIN webhook_endpoints e ON e.id=d.endpoint_id WHERE d.status IN ('PENDING','RETRY') AND e.enabled=TRUE " +
                        "AND (d.next_retry_at IS NULL OR d.next_retry_at<=NOW()) ORDER BY d.created_at LIMIT 50",
                (rs, row) -> new PendingDelivery(rs.getObject("id", UUID.class), rs.getString("tenant_id"), rs.getString("event_type"),
                        rs.getString("payload"), rs.getString("url"), rs.getString("secret")));
        for (PendingDelivery item : pending) attempt(item);
    }

    private void attempt(PendingDelivery item) {
        long started = System.nanoTime(); Integer statusCode = null; String error = null;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(item.url())).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("X-SaaS-Event", item.eventType())
                    .header("X-SaaS-Signature", "sha256=" + signature(item.payload(), item.secret()))
                    .POST(HttpRequest.BodyPublishers.ofString(item.payload())).build();
            statusCode = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (statusCode < 200 || statusCode >= 300) error = "Endpoint returned HTTP " + statusCode;
        } catch (Exception ex) { error = ex.getClass().getSimpleName() + ": " + ex.getMessage(); }
        long responseMs = Duration.ofNanos(System.nanoTime() - started).toMillis();
        int count = jdbc.queryForObject("SELECT attempt_count FROM webhook_deliveries WHERE id=?", Integer.class, item.id()) + 1;
        String nextStatus = error == null ? "DELIVERED" : count >= 10 ? "DEAD" : "RETRY";
        Instant retryAt = error == null || count >= 10 ? null : Instant.now().plusSeconds(Math.min(3600, 15L * (1L << Math.min(count - 1, 8))));
        jdbc.update("UPDATE webhook_deliveries SET status=?,status_code=?,response_time_ms=?,attempt_count=?,attempted_at=NOW(),next_retry_at=?,last_error=? WHERE id=?",
                nextStatus, statusCode, responseMs, count, retryAt == null ? null : Timestamp.from(retryAt), error, item.id());
        if ("DEAD".equals(nextStatus)) {
            jdbc.update("INSERT INTO outbox_dead_letter(tenant_id,original_id,aggregate_type,event_type,payload,error_message,retry_count,failed_at) " +
                    "VALUES(?,?,'WEBHOOK',?,?::jsonb,?, ?,NOW())", item.tenantId(), item.id(), item.eventType(), item.payload(), error, count);
        }
    }

    public static String signature(String payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private void validate(EndpointRequest request) {
        if (request.name() == null || request.name().isBlank() || request.name().length() > 120) throw new IllegalArgumentException("Name is required");
        URI uri;
        try { uri = URI.create(request.url()); } catch (Exception e) { throw new IllegalArgumentException("A valid webhook URL is required"); }
        if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())) || uri.getHost() == null || uri.getUserInfo() != null)
            throw new IllegalArgumentException("Webhook URL must be an HTTP or HTTPS URL without embedded credentials");
        Set<String> allowed = Set.of("ticket.created", "ticket.updated", "invoice.paid");
        if (request.eventTypes() == null || request.eventTypes().isEmpty() || !allowed.containsAll(request.eventTypes()))
            throw new IllegalArgumentException("Select one or more supported event types");
    }

    private String slots(int count) { return String.join(",", Collections.nCopies(count, "?")); }

    public record EndpointRequest(String name, String url, List<String> eventTypes, boolean enabled) {}
    public record Endpoint(UUID id, String name, String url, List<String> eventTypes, boolean enabled, Instant createdAt) {}
    public record Created(UUID id, String secret) {}
    public record Delivery(UUID id, UUID endpointId, String eventType, String status, Integer statusCode, Long responseTimeMs,
                           int attemptCount, Instant attemptedAt, Instant createdAt, String lastError) {}
    private record PendingDelivery(UUID id, String tenantId, String eventType, String payload, String url, String secret) {}
}
