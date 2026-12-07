package com.saas.platform.outbox;

import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.saas.platform.integration.WebhookService;

import javax.sql.DataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Component
public class OutboxPoller {

    private static final int MAX_RETRIES = 10;
    private static final long BASE_DELAY_MINUTES = 2;

    private final OutboxRepository outboxRepository;
    private final RabbitTemplate rabbitTemplate;
    private final JdbcTemplate jdbcTemplate;
    private final WebhookService webhookService;

    public OutboxPoller(OutboxRepository outboxRepository,
                       RabbitTemplate rabbitTemplate,
                       DataSource dataSource,
                       WebhookService webhookService) {
        this.outboxRepository = outboxRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.webhookService = webhookService;
    }

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void poll() {
        List<OutboxEvent> pending = outboxRepository.findPendingEvents(Instant.now());

        for (OutboxEvent event : pending) {
            try {
                rabbitTemplate.convertAndSend("saas.events",
                    event.getAggregateType().toLowerCase() + "." + event.getEventType().toLowerCase(),
                    event.getPayload());

                webhookService.enqueue(event);

                event.setProcessedAt(Instant.now());
                outboxRepository.save(event);
            } catch (AmqpException e) {
                handleFailure(event, e.getMessage());
            }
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
            event.getRetryCount(), Instant.now());

        outboxRepository.delete(event);
    }
}
