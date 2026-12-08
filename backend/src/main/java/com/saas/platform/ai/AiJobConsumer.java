package com.saas.platform.ai;

import com.saas.platform.tenant.TenantContext;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Component
@ConditionalOnProperty(prefix = "app.messaging.rabbit", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AiJobConsumer {

    private final AiService aiService;

    public AiJobConsumer(AiService aiService) {
        this.aiService = aiService;
    }

    @RabbitListener(queues = "ai.jobs.image")
    public void processImageJob(AiJobMessage message) {
        TenantContext.setCurrentTenant(message.tenantId());
        try {
            aiService.generateImage(message.prompt());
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
