package com.saas.platform.workspace;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspace-settings")
public class WorkspaceSettingsController {
    private final WorkspaceSettingsService service;

    public WorkspaceSettingsController(WorkspaceSettingsService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<WorkspaceSettingsResponse> get(@AuthenticationPrincipal JwtAuthentication principal) {
        return ResponseEntity.ok(WorkspaceSettingsResponse.from(service.getOrCreate(principal.tenantId())));
    }

    @PutMapping
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<WorkspaceSettingsResponse> update(@Valid @RequestBody UpdateWorkspaceSettingsRequest request,
                                                            @AuthenticationPrincipal JwtAuthentication principal) {
        return ResponseEntity.ok(WorkspaceSettingsResponse.from(service.update(principal.tenantId(), request)));
    }

    public record UpdateWorkspaceSettingsRequest(Boolean notificationEmailEnabled, Boolean notificationDigestEnabled,
                                                 String defaultTicketRouting, String brandColor, String theme,
                                                 String timezone, @Email String supportSender,
                                                 @Min(1) @Max(3650) Integer dataRetentionDays) {}
    public record WorkspaceSettingsResponse(UUID id, String tenantId, boolean notificationEmailEnabled,
                                            boolean notificationDigestEnabled, String defaultTicketRouting,
                                            String brandColor, String theme, String timezone, String supportSender,
                                            int dataRetentionDays, Instant createdAt, Instant updatedAt) {
        static WorkspaceSettingsResponse from(WorkspaceSettings settings) {
            return new WorkspaceSettingsResponse(settings.getId(), settings.getTenant().getId(),
                    settings.isNotificationEmailEnabled(), settings.isNotificationDigestEnabled(),
                    settings.getDefaultTicketRouting(), settings.getBrandColor(), settings.getTheme(),
                    settings.getTimezone(), settings.getSupportSender(), settings.getDataRetentionDays(),
                    settings.getCreatedAt(), settings.getUpdatedAt());
        }
    }
}
