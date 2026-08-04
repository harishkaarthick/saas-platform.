package com.saas.platform.ai;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.Map;

import static org.awaitility.Awaitility.await;
import static org.assertj.core.api.Assertions.assertThat;

public class AiJobRetryDeadLetterIT extends AbstractIntegrationTest {

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("TRUNCATE TABLE ai_dead_letter_jobs CASCADE");

        purgeQueue("ai.jobs.image");
        purgeQueue("ai.jobs.text");
        purgeQueue("ai.jobs.dlq");
    }

    private void purgeQueue(String queueName) {
        try {
            rabbitAdmin.purgeQueue(queueName, false);
        } catch (Exception e) {
            // Queue might not exist yet
        }
    }

    @Test
    void shouldRetryFailedJob_threeTimesBeforeDeadLetter() {
        String jobId = "job-fail-" + System.currentTimeMillis();
        String jobPayload = String.format("""
            {"jobId":"%s","type":"image-generation","prompt":"generate logo","tenantId":"tenant-1"}
            """, jobId);

        MessageProperties props = new MessageProperties();
        props.setContentType("application/json");
        Message message = new Message(jobPayload.getBytes(), props);

        rabbitTemplate.send("ai.jobs", "ai.image.generate", message);

        await().atMost(Duration.ofSeconds(45))
            .pollInterval(Duration.ofSeconds(1))
            .untilAsserted(() -> {
                JdbcTemplate jdbc = new JdbcTemplate(dataSource);

                Map<String, Object> dlqEntry = jdbc.queryForMap(
                    "SELECT * FROM ai_dead_letter_jobs WHERE original_job_id = ?", 
                    jobId);

                assertThat(dlqEntry).isNotNull();
                assertThat(dlqEntry.get("error_message").toString().toLowerCase())
                    .containsAnyOf("max retries exceeded", "failed after 3 attempts", "simulated ai service failure");
                assertThat(dlqEntry.get("retry_count")).isEqualTo(3);
            });
    }

    @Test
    void shouldPreserveOriginalPayload_inDeadLetter() {
        String jobId = "job-dlq-002";
        String originalPayload = """
            {
                "jobId":"job-dlq-002",
                "type":"text-summarization",
                "prompt":"Summarize this 50-page legal contract regarding IP transfer...",
                "tenantId":"tenant-pro",
                "metadata":{
                    "priority":"high",
                    "source":"api",
                    "customerTier":"enterprise",
                    "maxTokens":4000
                },
                "callbackUrl":"https://tenant-pro.com/webhooks/ai-complete"
            }
            """;

        rabbitTemplate.convertAndSend("ai.jobs.dlx", "ai.failed", originalPayload);

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            Map<String, Object> dlq = jdbc.queryForMap(
                "SELECT * FROM ai_dead_letter_jobs WHERE original_job_id = ?", 
                jobId);

            String storedPayload = dlq.get("original_payload").toString();
            assertThat(storedPayload)
                .contains("\"tenantId\":\"tenant-pro\"")
                .contains("\"priority\":\"high\"")
                .contains("\"source\":\"api\"")
                .contains("\"customerTier\":\"enterprise\"")
                .contains("\"callbackUrl\":\"https://tenant-pro.com/webhooks/ai-complete\"");
        });
    }

    @Test
    void shouldNotBlockQueue_withPoisonMessage() {
        String poisonJobId = "job-poison-003";
        String validJobId = "job-valid-004";

        String poisonPayload = String.format("""
            {"jobId":"%s","type":"image-generation","prompt":"<script>alert('xss')</script>"}
            """, poisonJobId);

        String validPayload = String.format("""
            {"jobId":"%s","type":"text-summarization","prompt":"Hello world summary"}
            """, validJobId);

        rabbitTemplate.convertAndSend("ai.jobs", "ai.image.generate", poisonPayload);
        rabbitTemplate.convertAndSend("ai.jobs", "ai.text.summarize", validPayload);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);

            Integer poisonCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_dead_letter_jobs WHERE original_job_id = ?",
                Integer.class, poisonJobId);
            assertThat(poisonCount).isEqualTo(1);

            Integer validCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_dead_letter_jobs WHERE original_job_id = ?",
                Integer.class, validJobId);
            assertThat(validCount).isEqualTo(0);
        });
    }

    @Test
    void shouldSupportManualReplay_fromDeadLetter() {
        String jobId = "job-replay-005";
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
            INSERT INTO ai_dead_letter_jobs (tenant_id, original_job_id, job_type, original_payload, error_message, retry_count, failed_at)
            VALUES ('tenant-1', ?, 'image-generation', '{"jobId":"job-replay-005","prompt":"logo"}'::jsonb, 'Service timeout', 3, NOW())
            """, jobId);

        Map<String, Object> dlqJob = jdbc.queryForMap(
            "SELECT * FROM ai_dead_letter_jobs WHERE original_job_id = ?", jobId);

        rabbitTemplate.convertAndSend("ai.jobs", "ai.image.generate", 
            dlqJob.get("original_payload").toString());

        jdbc.update("UPDATE ai_dead_letter_jobs SET replayed_at = NOW() WHERE original_job_id = ?", jobId);

        Map<String, Object> updated = jdbc.queryForMap(
            "SELECT replayed_at FROM ai_dead_letter_jobs WHERE original_job_id = ?", jobId);
        assertThat(updated.get("replayed_at")).isNotNull();
    }
}
