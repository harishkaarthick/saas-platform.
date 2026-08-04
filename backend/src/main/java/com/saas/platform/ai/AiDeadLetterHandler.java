package com.saas.platform.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.Map;

@Component
public class AiDeadLetterHandler {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AiDeadLetterHandler(DataSource dataSource, ObjectMapper objectMapper) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.objectMapper = objectMapper;
    }

    @RabbitListener(queues = "ai.jobs.dlq")
    public void handleDeadLetter(String message) {
        try {
            Map<String, Object> payload = objectMapper.readValue(message, new TypeReference<>() {});
            String jobId = (String) payload.get("jobId");
            String tenantId = (String) payload.get("tenantId");
            String jobType = (String) payload.get("type");

            jdbcTemplate.update("""
                INSERT INTO ai_dead_letter_jobs 
                (tenant_id, original_job_id, job_type, original_payload, error_message, retry_count, failed_at)
                VALUES (?, ?, ?, ?::jsonb, 'Max retries exceeded', 3, ?)
                ON CONFLICT (original_job_id) DO NOTHING
                """, tenantId, jobId, jobType, message, Instant.now());
        } catch (Exception e) {
            // Log and alert ops team
            System.err.println("Failed to process DLX message: " + e.getMessage());
        }
    }
}
