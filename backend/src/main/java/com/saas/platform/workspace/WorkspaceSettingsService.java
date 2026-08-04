package com.saas.platform.workspace;

import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class WorkspaceSettingsService {
    private final WorkspaceSettingsRepository repository;
    private final TenantRepository tenantRepository;

    public WorkspaceSettingsService(WorkspaceSettingsRepository repository, TenantRepository tenantRepository) {
        this.repository = repository;
        this.tenantRepository = tenantRepository;
    }

    @Transactional
    public WorkspaceSettings getOrCreate(String tenantId) {
        return repository.findByTenantId(tenantId).orElseGet(() -> {
            Tenant tenant = tenantRepository.findById(tenantId).orElseThrow(() -> new IllegalArgumentException("Unknown tenant"));
            WorkspaceSettings settings = new WorkspaceSettings();
            settings.setTenant(tenant);
            return repository.save(settings);
        });
    }

    @Transactional
    public WorkspaceSettings update(String tenantId, WorkspaceSettingsController.UpdateWorkspaceSettingsRequest request) {
        WorkspaceSettings settings = getOrCreate(tenantId);
        if (request.notificationEmailEnabled() != null) settings.setNotificationEmailEnabled(request.notificationEmailEnabled());
        if (request.notificationDigestEnabled() != null) settings.setNotificationDigestEnabled(request.notificationDigestEnabled());
        if (request.defaultTicketRouting() != null) settings.setDefaultTicketRouting(request.defaultTicketRouting());
        if (request.brandColor() != null) settings.setBrandColor(request.brandColor());
        if (request.theme() != null) settings.setTheme(request.theme());
        if (request.timezone() != null) settings.setTimezone(request.timezone());
        if (request.supportSender() != null) settings.setSupportSender(request.supportSender());
        if (request.dataRetentionDays() != null) settings.setDataRetentionDays(request.dataRetentionDays());
        settings.setUpdatedAt(Instant.now());
        return repository.save(settings);
    }
}
