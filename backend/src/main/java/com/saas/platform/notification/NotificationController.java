package com.saas.platform.notification;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.tenant.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationRepository repository;

    public NotificationController(NotificationRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountResponse> unreadCount(@AuthenticationPrincipal JwtAuthentication principal) {
        long count = repository.countByTenantIdAndUserIdAndReadAtIsNull(TenantContext.getCurrentTenant(), principal.userId());
        return ResponseEntity.ok(new UnreadCountResponse(count));
    }

    public record UnreadCountResponse(long count) {}
}
