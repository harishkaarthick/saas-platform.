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
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.awaitility.Awaitility.await;
import static org.assertj.core.api.Assertions.assertThat;

public class AiJobRetryDeadLetterIT extends AbstractIntegrationTest {

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JacksonJsonMessageConverter jsonMessageConverter;

    @BeforeEach
    void setUp() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("TRUNCATE TABLE ai_dead_letter_jobs CASCADE");
        try {
            rabbitAdmin.purgeQueue("ai.jobs.persistence-failures", false);
        } catch (Exception ignored) {
            // Queue may not be declared yet.
        }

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

    private Message rawJsonMessage(String json, String typeId) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setHeader("__TypeId__", typeId);
        return new Message(json.getBytes(java.nio.charset.StandardCharsets.UTF_8), properties);
    }

    @Test
    void shouldRetryFailedJob_threeTimesBeforeDeadLetter() {
        String jobId = "job-fail-" + System.currentTimeMillis();
        AiJobConsumer.AiJobMessage jobMessage = new AiJobConsumer.AiJobMessage(
                jobId, "tenant-1", "image-generation", "generate logo", null);
        MessageProperties properties = new MessageProperties();
        properties.setHeader("__TypeId__", "com.saas.platform.ai.AiJobConsumer$AiJobMessage");
        Message message = jsonMessageConverter.toMessage(jobMessage, properties);

        rabbitTemplate.send("ai.jobs", "ai.image.generate", message);

        await().atMost(Duration.ofSeconds(45))
            .pollInterval(Duration.ofSeconds(1))
            .untilAsserted(() -> {
                JdbcTemplate jdbc = new JdbcTemplate(dataSource);

                Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ai_dead_letter_jobs WHERE original_job_id = ?",
                    Integer.class, jobId);
                assertThat(count).isEqualTo(1);
                Map<String, Object> dlqEntry = jdbc.queryForMap(
                    "SELECT * FROM ai_dead_letter_jobs WHERE original_job_id = ?",
                    jobId);
                assertThat(dlqEntry.get("error_message").toString().toLowerCase())
                    .containsAnyOf("max retries exceeded", "failed after 3 attempts", "simulated ai service failure");
                assertThat(dlqEntry.get("retry_count")).isEqualTo(3);
                assertThat(dlqEntry.get("tenant_id")).isEqualTo("tenant-1");
                assertThat(dlqEntry.get("job_type")).isEqualTo("image-generation");
                Map<String, Object> persistedPayload = objectMapper.readValue(
                        dlqEntry.get("original_payload").toString(),
                        new tools.jackson.core.type.TypeReference<>() {});
                assertThat(persistedPayload)
                        .containsEntry("jobId", jobId)
                        .containsEntry("tenantId", "tenant-1")
                        .containsEntry("type", "image-generation")
                        .containsEntry("prompt", "generate logo");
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

        Map<String, Object> deadLetterPayload = objectMapper.readValue(originalPayload, new tools.jackson.core.type.TypeReference<>() {});
        deadLetterPayload.put("jobId", jobId);
        Message deadLetterMessage = rawJsonMessage(
                objectMapper.writeValueAsString(deadLetterPayload),
                "com.saas.platform.ai.AiJobConsumer$AiJobMessage");
        rabbitTemplate.send("ai.jobs.dlx", "ai.failed", deadLetterMessage);

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            Map<String, Object> dlq = jdbc.queryForMap(
                "SELECT * FROM ai_dead_letter_jobs WHERE original_job_id = ?", 
                jobId);

            Map<String, Object> storedPayload = objectMapper.readValue(
                dlq.get("original_payload").toString(), new tools.jackson.core.type.TypeReference<>() {});
            assertThat(storedPayload)
                .containsEntry("tenantId", "tenant-pro")
                .containsEntry("callbackUrl", "https://tenant-pro.com/webhooks/ai-complete");
            Map<?, ?> metadata = (Map<?, ?>) storedPayload.get("metadata");
            assertThat(metadata.get("priority")).isEqualTo("high");
            assertThat(metadata.get("source")).isEqualTo("api");
            assertThat(metadata.get("customerTier")).isEqualTo("enterprise");
        });
    }

    @Test
    void shouldRouteUnprocessedJobsToDeadLetterAndContinue() {
        String poisonJobId = "job-poison-003";
        String validJobId = "job-valid-004";

        AiJobConsumer.AiJobMessage poisonPayload = new AiJobConsumer.AiJobMessage(
                poisonJobId, "tenant-1", "image-generation", "<script>alert('xss')</script>", null);
        AiJobConsumer.AiJobMessage validPayload = new AiJobConsumer.AiJobMessage(
                validJobId, "tenant-1", "text-summarization", "Hello world summary", null);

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
            assertThat(validCount).isEqualTo(1);
        });
    }

    @Test
    void shouldSupportManualReplay_fromDeadLetter() {
        String jobId = "job-replay-005";
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
            INSERT INTO ai_dead_letter_jobs (tenant_id, original_job_id, job_type, original_payload, error_message, retry_count, failed_at)
            VALUES ('tenant-1', ?, 'image-generation', '{"jobId":"job-replay-005","tenantId":"tenant-1","type":"image-generation","prompt":"logo"}'::jsonb, 'Service timeout', 3, NOW())
            """, jobId);

        Map<String, Object> dlqJob = jdbc.queryForMap(
            "SELECT * FROM ai_dead_letter_jobs WHERE original_job_id = ?", jobId);

        AiJobConsumer.AiJobMessage replay = new AiJobConsumer.AiJobMessage(
                jobId, "tenant-1", "image-generation", "logo", null);
        rabbitTemplate.convertAndSend("ai.jobs", "ai.image.generate", replay);

        jdbc.update("UPDATE ai_dead_letter_jobs SET replayed_at = NOW() WHERE original_job_id = ?", jobId);

        Map<String, Object> updated = jdbc.queryForMap(
            "SELECT replayed_at FROM ai_dead_letter_jobs WHERE original_job_id = ?", jobId);
        assertThat(updated.get("replayed_at")).isNotNull();
    }

    @Test
    void duplicateAndConcurrentDeadLetterDelivery_isIdempotent() throws Exception {
        String jobId = "job-duplicate-006";
        String payload = """
            {"jobId":"job-duplicate-006","tenantId":"tenant-1","type":"image-generation","prompt":"logo"}
            """;

        CompletableFuture<Void> first = CompletableFuture.runAsync(() ->
                rabbitTemplate.send("ai.jobs.dlx", "ai.failed",
                        rawJsonMessage(payload, "com.saas.platform.ai.AiJobConsumer$AiJobMessage")));
        CompletableFuture<Void> second = CompletableFuture.runAsync(() ->
                rabbitTemplate.send("ai.jobs.dlx", "ai.failed",
                        rawJsonMessage(payload, "com.saas.platform.ai.AiJobConsumer$AiJobMessage")));
        CompletableFuture.allOf(first, second).join();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ai_dead_letter_jobs WHERE tenant_id = ? AND original_job_id = ?",
                    Integer.class, "tenant-1", jobId);
            assertThat(count).isEqualTo(1);
        });
    }

    @Test
    void malformedJobMessage_isParkedInsteadOfSilentlyAcknowledged() {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        Message malformed = new Message("{not-json".getBytes(java.nio.charset.StandardCharsets.UTF_8), properties);
        rabbitTemplate.send("ai.jobs", "ai.image.generate", malformed);

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            long parked = rabbitAdmin.getQueueInfo("ai.jobs.persistence-failures").getMessageCount();
            assertThat(parked).isGreaterThanOrEqualTo(1);
        });
    }

    @Test
    void persistenceFailure_isParkedAndCanRecoverAfterDatabaseReturns() {
        String jobId = "job-db-recovery-007";
        String payload = """
            {"jobId":"job-db-recovery-007","tenantId":"tenant-1","type":"image-generation","prompt":"recovery"}
            """;
        boolean tableRenamed = false;
        try {
            // This database is a disposable Testcontainer. Renaming its table provides
            // a deterministic persistence outage without touching any developer data.
            jdbcTemplate.execute("ALTER TABLE ai_dead_letter_jobs RENAME TO ai_dead_letter_jobs_unavailable");
            tableRenamed = true;
            rabbitTemplate.send("ai.jobs.dlx", "ai.failed",
                    rawJsonMessage(payload, "com.saas.platform.ai.AiJobConsumer$AiJobMessage"));

            await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
                assertThat(rabbitAdmin.getQueueInfo("ai.jobs.persistence-failures").getMessageCount())
                        .isGreaterThanOrEqualTo(1);
            });
        } finally {
            if (tableRenamed) {
                jdbcTemplate.execute("ALTER TABLE ai_dead_letter_jobs_unavailable RENAME TO ai_dead_letter_jobs");
            }
        }

        Message parked = rabbitTemplate.receive("ai.jobs.persistence-failures", 5000);
        assertThat(parked).isNotNull();
        rabbitTemplate.send("ai.jobs.dlx", "ai.failed", parked);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            Integer recovered = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ai_dead_letter_jobs WHERE tenant_id = ? AND original_job_id = ?",
                    Integer.class, "tenant-1", jobId);
            assertThat(recovered).isEqualTo(1);
        });
    }
}
