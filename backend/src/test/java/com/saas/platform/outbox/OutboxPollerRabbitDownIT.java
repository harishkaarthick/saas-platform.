package com.saas.platform.outbox;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.integration.WebhookService;
import com.saas.platform.ticket.TicketPriority;
import com.saas.platform.ticket.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@TestPropertySource(properties = "app.outbox.poller.fixed-delay-ms=3600000")
class OutboxPollerRabbitDownIT extends AbstractIntegrationTest {
    @Autowired OutboxPoller outboxPoller;
    @Autowired DataSource dataSource;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired TicketService ticketService;
    @MockitoBean RabbitTemplate rabbitTemplate;
    @MockitoBean WebhookService webhookService;

    private JdbcTemplate jdbc;
    private final AtomicReference<CorrelationData.Confirm> brokerConfirmation = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("TRUNCATE TABLE outbox_events, outbox_dead_letter CASCADE");
        brokerConfirmation.set(new CorrelationData.Confirm(true, null));
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(brokerConfirmation.get());
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));
    }

    private void rejectedPublisherConfirmations(String reason) {
        brokerConfirmation.set(new CorrelationData.Confirm(false, reason));
    }

    private UUID insertEvent(String aggregateId, String eventType, int retries) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO outbox_events (id, tenant_id, aggregate_type, aggregate_id, event_type, payload, retry_count, created_at)
            VALUES (?, 'tenant-1', 'Order', ?, ?, '{"orderId":"%s"}'::jsonb, ?, NOW())
            """.formatted(aggregateId), id, aggregateId, eventType, retries);
        return id;
    }

    @Test
    void negativeBrokerConfirmationRetainsEventAndSchedulesRetry() {
        rejectedPublisherConfirmations("broker unavailable");
        UUID id = insertEvent("order-101", "OrderCreated", 0);

        outboxPoller.poll();

        var row = jdbc.queryForMap("SELECT retry_count, next_retry_at, processed_at FROM outbox_events WHERE id = ?", id);
        assertThat(row.get("retry_count")).isEqualTo(1);
        assertThat(row.get("next_retry_at")).isNotNull();
        assertThat(row.get("processed_at")).isNull();
    }

    @Test
    void eventPublishesAfterBrokerRecoveryAndIsMarkedProcessed() {
        rejectedPublisherConfirmations("broker unavailable");
        UUID id = insertEvent("order-102", "OrderShipped", 0);
        outboxPoller.poll();
        jdbc.update("UPDATE outbox_events SET next_retry_at = (NOW() AT TIME ZONE 'UTC') - INTERVAL '1 second' WHERE id = ?", id);

        brokerConfirmation.set(new CorrelationData.Confirm(true, null));
        outboxPoller.poll();

        var row = jdbc.queryForMap("SELECT retry_count, processed_at FROM outbox_events WHERE id = ?", id);
        assertThat(row.get("retry_count")).isEqualTo(1);
        assertThat(row.get("processed_at")).isNotNull();
        verify(rabbitTemplate, times(2)).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));
    }

    @Test
    void retriesUseExponentialBackoffWithoutChangingProductionInterval() {
        rejectedPublisherConfirmations("broker unavailable");
        UUID[] ids = new UUID[3];
        for (int attempt = 0; attempt < ids.length; attempt++) {
            ids[attempt] = insertEvent("retry-" + attempt, "RetryEvent", attempt);
        }
        outboxPoller.poll();

        for (int attempt = 0; attempt < ids.length; attempt++) {
            var row = jdbc.queryForMap("SELECT retry_count, next_retry_at FROM outbox_events WHERE id = ?", ids[attempt]);
            int retryCount = attempt + 1;
            assertThat(row.get("retry_count")).isEqualTo(retryCount);
            long expectedSeconds = Duration.ofMinutes(1L << retryCount).toSeconds();
            Integer withinExpectedRange = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM outbox_events
                    WHERE id = ?
                      AND next_retry_at >= (NOW() AT TIME ZONE 'UTC') + (? * INTERVAL '1 second')
                      AND next_retry_at <= (NOW() AT TIME ZONE 'UTC') + (? * INTERVAL '1 second')
                    """, Integer.class, ids[attempt], expectedSeconds - 5, expectedSeconds + 10);
            assertThat(withinExpectedRange).isEqualTo(1);
        }
    }

    @Test
    void rejectedConfirmationMovesExhaustedEventToDeadLetter() {
        rejectedPublisherConfirmations("broker unavailable");
        UUID id = insertEvent("order-103", "PaymentFailed", 10);

        outboxPoller.poll();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events WHERE id = ?", Integer.class, id)).isZero();
        var deadLetter = jdbc.queryForMap("SELECT retry_count, payload::text FROM outbox_dead_letter WHERE original_id = ?", id);
        assertThat(deadLetter.get("retry_count")).isEqualTo(11);
        assertThat(deadLetter.get("payload").toString()).contains("order-103");
    }

    @Test
    void publishedEventIsRedeliveredIfDatabaseWorkRollsBackAfterPublish() {
        UUID id = insertEvent("order-crash-window", "OrderCreated", 0);
        doThrow(new IllegalStateException("simulated failure after broker confirmation"))
                .when(webhookService).enqueue(any(OutboxEvent.class));

        assertThatThrownBy(outboxPoller::poll).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT processed_at FROM outbox_events WHERE id = ?", java.sql.Timestamp.class, id)).isNull();

        org.mockito.Mockito.reset(webhookService);
        outboxPoller.poll();
        assertThat(jdbc.queryForObject("SELECT processed_at FROM outbox_events WHERE id = ?", java.sql.Timestamp.class, id)).isNotNull();
        verify(rabbitTemplate, times(2)).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));
    }

    @Test
    void concurrentPollersShareDatabaseLockAndPublishOnlyOnce() {
        UUID id = insertEvent("order-concurrent", "OrderCreated", 0);
        CompletableFuture<Void> first = CompletableFuture.runAsync(outboxPoller::poll);
        CompletableFuture<Void> second = CompletableFuture.runAsync(outboxPoller::poll);
        CompletableFuture.allOf(first, second).join();

        assertThat(jdbc.queryForObject("SELECT processed_at FROM outbox_events WHERE id = ?", java.sql.Timestamp.class, id)).isNotNull();
        verify(rabbitTemplate, times(1)).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));
    }

    @Test
    void businessChangeAndOutboxEventRollbackTogether() {
        var owner = testDataFactory.owner("outbox-transaction-tenant");
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> transaction.execute(status -> {
            ticketService.createTicket(owner.getTenant(), owner.getUser(), "Atomic event", "Description",
                    TicketPriority.HIGH, "neutral");
            throw new IllegalStateException("force rollback");
        })).isInstanceOf(IllegalStateException.class).hasMessage("force rollback");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tickets WHERE tenant_id = ?", Integer.class,
                "outbox-transaction-tenant")).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events WHERE tenant_id = ?", Integer.class,
                "outbox-transaction-tenant")).isZero();
    }
}
