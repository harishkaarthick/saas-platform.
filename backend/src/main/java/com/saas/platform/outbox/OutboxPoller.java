package com.saas.platform.outbox;

import org.springframework.amqp.AmqpException;
import org.springframework.amqp.AmqpIOException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import com.saas.platform.integration.WebhookService;

import javax.sql.DataSource;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
@ConditionalOnProperty(prefix = "app.messaging.rabbit", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPoller {

    private static final int MAX_RETRIES = 10;
    private static final long BASE_DELAY_MINUTES = 2;

    private final OutboxRepository outboxRepository;
    private final RabbitTemplate rabbitTemplate;
    private final JdbcTemplate jdbcTemplate;
    private final WebhookService webhookService;
    private final long publisherConfirmTimeoutMillis;

    public OutboxPoller(OutboxRepository outboxRepository,
                       RabbitTemplate rabbitTemplate,
                       DataSource dataSource,
                       WebhookService webhookService,
                       @Value("${app.outbox.publisher-confirm-timeout-ms:5000}") long publisherConfirmTimeoutMillis) {
        this.outboxRepository = outboxRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.webhookService = webhookService;
        this.publisherConfirmTimeoutMillis = publisherConfirmTimeoutMillis;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poller.fixed-delay-ms:5000}")
    @Transactional
    public void poll() {
        // This scheduled worker can run in every application replica. A transaction-scoped
        // advisory lock makes one replica the dispatcher for this database at a time, so two
        // pollers cannot publish the same pending rows concurrently. It is released on commit,
        // rollback, or connection loss.
        Boolean dispatcherLockAcquired = jdbcTemplate.queryForObject(
                "SELECT pg_try_advisory_xact_lock(1464842321)", Boolean.class);
        if (!Boolean.TRUE.equals(dispatcherLockAcquired)) {
            return;
        }

        List<OutboxEvent> pending = outboxRepository.findPendingEvents(Instant.now());

        for (OutboxEvent event : pending) {
            try {
                publishAndAwaitConfirmation(event);

                webhookService.enqueue(event);

                event.setProcessedAt(Instant.now());
                outboxRepository.save(event);
            } catch (AmqpException e) {
                handleFailure(event, e.getMessage());
            }
        }
    }

    private void publishAndAwaitConfirmation(OutboxEvent event) {
        CorrelationData correlation = new CorrelationData(event.getId().toString());
        String routingKey = event.getAggregateType().toLowerCase() + "." + event.getEventType().toLowerCase();
        rabbitTemplate.convertAndSend("saas.events", routingKey, event.getPayload(), correlation);
        try {
            CorrelationData.Confirm confirmation = correlation.getFuture()
                    .get(publisherConfirmTimeoutMillis, TimeUnit.MILLISECONDS);
            if (!confirmation.ack()) {
                throw new AmqpException("RabbitMQ negatively acknowledged outbox event: " + confirmation.reason());
            }
            if (correlation.getReturned() != null) {
                throw new AmqpException("RabbitMQ returned unroutable outbox event: " + correlation.getReturned().getReplyText());
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AmqpIOException(new IOException("Interrupted while awaiting RabbitMQ publisher confirm", exception));
        } catch (ExecutionException | TimeoutException exception) {
            throw new AmqpException("Could not confirm outbox event delivery to RabbitMQ", exception);
        }
    }

    private void handleFailure(OutboxEvent event, String errorMessage) {
        int newRetryCount = event.getRetryCount() + 1;
        event.setRetryCount(newRetryCount);

        long delayMinutes = (long) Math.pow(BASE_DELAY_MINUTES, newRetryCount);
        event.setNextRetryAt(Instant.now().plus(Duration.ofMinutes(delayMinutes)));
        outboxRepository.save(event);

        if (newRetryCount >= MAX_RETRIES) {
            moveToDeadLetter(event, errorMessage);
        }
    }

    private void moveToDeadLetter(OutboxEvent event, String errorMessage) {
        jdbcTemplate.update("""
            INSERT INTO outbox_dead_letter (tenant_id, original_id, aggregate_type, event_type, payload, error_message, retry_count, failed_at)
            VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, ?)
            """,
            event.getTenantId(), event.getId(), event.getAggregateType(),
            event.getEventType(), event.getPayload(), errorMessage,
            event.getRetryCount(), Timestamp.from(Instant.now()));

        outboxRepository.delete(event);
    }
}
