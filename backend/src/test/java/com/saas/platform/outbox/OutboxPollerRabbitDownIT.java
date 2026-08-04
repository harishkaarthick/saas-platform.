package com.saas.platform.outbox;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.Map;

import static org.awaitility.Awaitility.await;
import static org.assertj.core.api.Assertions.assertThat;

public class OutboxPollerRabbitDownIT extends AbstractIntegrationTest {

    @Autowired
    private OutboxPoller outboxPoller;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @BeforeEach
    void setUp() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("TRUNCATE TABLE outbox_events, outbox_dead_letter CASCADE");

        rabbitAdmin.declareExchange(new TopicExchange("saas.events"));
    }

    @Test
    void shouldRetainEvents_whenRabbitMQIsDown() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        String eventId = "evt-outbox-001";
        jdbc.update("""
            INSERT INTO outbox_events (id, tenant_id, aggregate_type, aggregate_id, event_type, payload, created_at)
            VALUES (?, 'tenant-1', 'Order', 'order-123', 'OrderCreated', ?::jsonb, NOW())
            """, eventId, "{\"orderId\":\"order-123\",\"amount\":99.99}");

        rabbitAdmin.deleteExchange("saas.events");
        outboxPoller.poll();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_events WHERE id = ?", 
                Integer.class, eventId);
            assertThat(count).isEqualTo(1);
        });

        Map<String, Object> event = jdbc.queryForMap(
            "SELECT retry_count, next_retry_at FROM outbox_events WHERE id = ?", eventId);
        assertThat(event.get("retry_count")).isEqualTo(1);
        assertThat(event.get("next_retry_at")).isNotNull();
    }

    @Test
    void shouldDeliverEvents_whenRabbitMQRecovers() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        String eventId = "evt-outbox-002";
        jdbc.update("""
            INSERT INTO outbox_events (id, tenant_id, aggregate_type, aggregate_id, event_type, payload, retry_count, created_at)
            VALUES (?, 'tenant-1', 'Order', 'order-456', 'OrderShipped', '{}'::jsonb, 2, NOW() - INTERVAL '5 minutes')
            """, eventId);

        rabbitAdmin.deleteExchange("saas.events");
        rabbitAdmin.declareExchange(new TopicExchange("saas.events"));

        await().atMost(Duration.ofSeconds(10))
            .pollInterval(Duration.ofMillis(500))
            .untilAsserted(() -> {
                outboxPoller.poll();
                Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM outbox_events WHERE id = ?", 
                    Integer.class, eventId);
                assertThat(count).isEqualTo(0);
            });
    }

    @Test
    void shouldUseExponentialBackoff_onRepeatedFailure() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        rabbitAdmin.deleteExchange("saas.events");

        for (int i = 0; i < 3; i++) {
            jdbc.update("""
                INSERT INTO outbox_events (id, tenant_id, aggregate_type, event_type, payload, retry_count, next_retry_at, created_at)
                VALUES (?, 'tenant-1', 'Test', 'TestEvent', '{}'::jsonb, ?, NOW() - INTERVAL '1 minute', NOW())
                """, "retry-evt-" + i, i);
        }

        outboxPoller.poll();

        for (int i = 0; i < 3; i++) {
            Map<String, Object> row = jdbc.queryForMap(
                "SELECT retry_count, next_retry_at, created_at FROM outbox_events WHERE id = ?",
                "retry-evt-" + i);

            int newRetryCount = (Integer) row.get("retry_count");
            assertThat(newRetryCount).isEqualTo(i + 1);

            java.sql.Timestamp nextRetry = (java.sql.Timestamp) row.get("next_retry_at");
            java.sql.Timestamp created = (java.sql.Timestamp) row.get("created_at");
            long delayMinutes = (nextRetry.getTime() - created.getTime()) / 60000;

            long expectedMinDelay = (long) Math.pow(2, newRetryCount);
            assertThat(delayMinutes).isGreaterThanOrEqualTo(expectedMinDelay);
        }
    }

    @Test
    void shouldMoveToDeadLetter_afterMaxRetries() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        String eventId = "evt-dead-001";
        jdbc.update("""
            INSERT INTO outbox_events (id, tenant_id, aggregate_type, event_type, payload, retry_count, created_at)
            VALUES (?, 'tenant-1', 'Order', 'PaymentFailed', '{"reason":"card_declined"}'::jsonb, 10, NOW() - INTERVAL '1 hour')
            """, eventId);

        rabbitAdmin.deleteExchange("saas.events");
        outboxPoller.poll();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            Integer outboxCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_events WHERE id = ?", Integer.class, eventId);
            assertThat(outboxCount).isEqualTo(0);

            Integer dlqCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_dead_letter WHERE original_id = ?", Integer.class, eventId);
            assertThat(dlqCount).isEqualTo(1);
        });
    }
}
