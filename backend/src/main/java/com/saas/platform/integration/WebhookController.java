package com.saas.platform.integration;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.audit.Audited;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/integrations/webhooks")
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
@ConditionalOnProperty(prefix = "app.integrations.webhooks", name = "enabled", havingValue = "true", matchIfMissing = true)
public class WebhookController {
    private final WebhookService service;
    public WebhookController(WebhookService service) { this.service = service; }

    @GetMapping public List<WebhookService.Endpoint> list(@AuthenticationPrincipal JwtAuthentication principal) {
        return service.list(principal.tenantId());
    }
    @PostMapping @Audited(action = "WEBHOOK_CREATED", category = "INTEGRATION", entityType = "WebhookEndpoint")
    public WebhookService.Created create(@Valid @RequestBody WebhookService.EndpointRequest request,
                                                       @AuthenticationPrincipal JwtAuthentication principal) {
        return service.create(principal.tenantId(), request);
    }
    @PutMapping("/{id}") @Audited(action = "WEBHOOK_UPDATED", category = "INTEGRATION", entityType = "WebhookEndpoint")
    public void update(@PathVariable UUID id, @Valid @RequestBody WebhookService.EndpointRequest request,
                                             @AuthenticationPrincipal JwtAuthentication principal) {
        service.update(principal.tenantId(), id, request);
    }
    @DeleteMapping("/{id}") @Audited(action = "WEBHOOK_DELETED", category = "INTEGRATION", entityType = "WebhookEndpoint")
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal JwtAuthentication principal) {
        service.delete(principal.tenantId(), id);
    }
    @PostMapping("/{id}/test") @Audited(action = "WEBHOOK_TEST_SENT", category = "INTEGRATION", entityType = "WebhookEndpoint")
    public WebhookService.Created test(@PathVariable UUID id,
                                                                    @AuthenticationPrincipal JwtAuthentication principal) {
        return new WebhookService.Created(service.test(principal.tenantId(), id), null);
    }
    @GetMapping("/deliveries") public List<WebhookService.Delivery> deliveries(
            @RequestParam(defaultValue = "50") int limit, @AuthenticationPrincipal JwtAuthentication principal) {
        return service.deliveries(principal.tenantId(), limit);
    }
}
