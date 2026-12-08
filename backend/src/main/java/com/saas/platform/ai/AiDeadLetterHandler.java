package com.saas.platform.ai;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.type.TypeReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import javax.sql.DataSource;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "app.messaging.rabbit", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AiDeadLetterHandler {
    private static final Logger log = LoggerFactory.getLogger(AiDeadLetterHandler.class);

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AiDeadLetterHandler(DataSource dataSource, ObjectMapper objectMapper) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.objectMapper = objectMapper;
    }

    @RabbitListener(queues = "ai.jobs.dlq", containerFactory = "aiDeadLetterListenerContainerFactory")
    public void handleDeadLetter(byte[] messageBody) {
        try {
            // RabbitMQ preserves the original __TypeId__ header when a failed job is
            // dead-lettered. Read the body directly so that header cannot force the
            // listener converter to materialize an AiJobMessage instead of this raw
            // JSON payload.
            Map<String, Object> payload = objectMapper.readValue(messageBody, new TypeReference<>() {});
            String jobId = requiredString(payload, "jobId");
            String tenantId = requiredString(payload, "tenantId");
            String jobType = requiredString(payload, "type");
            String serializedPayload = objectMapper.writeValueAsString(payload);

            jdbcTemplate.update("""
                INSERT INTO ai_dead_letter_jobs 
                (tenant_id, original_job_id, job_type, original_payload, error_message, retry_count, failed_at)
                VALUES (?, ?, ?, ?::jsonb, 'Max retries exceeded', 3, ?)
                ON CONFLICT (tenant_id, original_job_id) DO NOTHING
                """, tenantId, jobId, jobType, serializedPayload, Timestamp.from(Instant.now()));
        } catch (Exception exception) {
            // Let the configured listener retry run; exhausted retries are parked on
            // ai.jobs.persistence-failures instead of being acknowledged and discarded.
            log.error("Failed to persist AI dead-letter message; broker retry will apply", exception);
            throw new IllegalStateException("AI dead-letter persistence failed", exception);
        }
    }

    private static String requiredString(Map<String, Object> payload, String field) {
        Object value = payload.get(field);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("AI dead-letter payload is missing " + field);
        }
        return text;
    }
}
