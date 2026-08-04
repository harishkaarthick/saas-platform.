package com.saas.platform.ai;

import com.saas.platform.tenant.TenantContext;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class AiJobConsumer {

    private final AiService aiService;
    private final AiJobRepository aiJobRepository;

    public AiJobConsumer(AiService aiService, AiJobRepository aiJobRepository) {
        this.aiService = aiService;
        this.aiJobRepository = aiJobRepository;
    }

    @RabbitListener(queues = "ai.jobs.image")
    public void processImageJob(AiJobMessage message) {
        TenantContext.setCurrentTenant(message.tenantId());
        try {
            // Simulate AI processing that always fails for testing
            throw new RuntimeException("Simulated AI service failure for DLX testing");
        } finally {
            TenantContext.clear();
        }
    }

    @RabbitListener(queues = "ai.jobs.text")
    public void processTextJob(AiJobMessage message) {
        TenantContext.setCurrentTenant(message.tenantId());
        try {
            aiService.summarize(message.prompt());
        } finally {
            TenantContext.clear();
        }
    }

    public record AiJobMessage(String jobId, String tenantId, String type, String prompt, String callbackUrl) {}
}
