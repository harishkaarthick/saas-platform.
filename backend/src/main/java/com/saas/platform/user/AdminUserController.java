package com.saas.platform.user;

import com.saas.platform.audit.Audited;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.user.AdminUserDtos.*;
import com.saas.platform.user.AdminUserService.UserFilter;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','SECURITY_ADMIN','OWNER','ADMIN')")
public class AdminUserController {
    private final AdminUserService service;

    public AdminUserController(AdminUserService service) {
        this.service = service;
    }

    @GetMapping
    @Audited(action = "Search Users", category = "USER_MANAGEMENT", entityType = "User")
    public Page<UserResponse> list(@AuthenticationPrincipal JwtAuthentication principal,
                                   @RequestParam(required = false) String search,
                                   @RequestParam(required = false) UserRole role,
                                   @RequestParam(required = false) UserStatus status,
                                   @RequestParam(required = false) Boolean emailVerified,
                                   @RequestParam(required = false) Boolean mfaEnabled,
                                   @RequestParam(required = false) String organization,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant registrationFrom,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant registrationTo,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant lastLoginFrom,
                                   @RequestParam(required = false) UUID createdBy,
                                   Pageable pageable) {
        return service.search(principal.tenantId(), new UserFilter(search, role, status, emailVerified, mfaEnabled, organization, registrationFrom, registrationTo, lastLoginFrom, createdBy), pageable);
    }

    @GetMapping("/dashboard")
    public UserDashboardResponse dashboard(@AuthenticationPrincipal JwtAuthentication principal) {
        return service.dashboard(principal.tenantId());
    }

    @GetMapping("/permissions")
    public List<PermissionSummary> permissions() {
        return service.permissionSummary();
    }

    @GetMapping("/{id}")
    public UserResponse get(@AuthenticationPrincipal JwtAuthentication principal, @PathVariable UUID id) {
        return service.get(principal.tenantId(), id);
    }

    @PostMapping
    @Audited(action = "User Created", category = "USER_MANAGEMENT", entityType = "User")
    public UserResponse create(@AuthenticationPrincipal JwtAuthentication principal, @Valid @RequestBody CreateUserRequest request) {
        return service.create(principal.tenantId(), principal, request);
    }

    @PutMapping("/{id}")
    @Audited(action = "User Updated", category = "USER_MANAGEMENT", entityType = "User")
    public UserResponse update(@AuthenticationPrincipal JwtAuthentication principal, @PathVariable UUID id,
                               @Valid @RequestBody UpdateUserRequest request) {
        return service.update(principal.tenantId(), id, principal, request);
    }

    @PatchMapping("/{id}/status")
    @Audited(action = "Status Changed", category = "USER_MANAGEMENT", entityType = "User")
    public UserResponse status(@AuthenticationPrincipal JwtAuthentication principal, @PathVariable UUID id,
                               @Valid @RequestBody UpdateStatusRequest request) {
        return service.changeStatus(principal.tenantId(), id, principal, request.status());
    }

    @PatchMapping("/{id}/role")
    @Audited(action = "Role Changed", category = "USER_MANAGEMENT", entityType = "User")
    public UserResponse role(@AuthenticationPrincipal JwtAuthentication principal, @PathVariable UUID id,
                             @Valid @RequestBody UpdateRoleRequest request) {
        return service.changeRole(principal.tenantId(), id, principal, request.role());
    }

    @PostMapping("/{id}/invite")
    @Audited(action = "Invitation Sent", category = "USER_MANAGEMENT", entityType = "User")
    public UserResponse invite(@AuthenticationPrincipal JwtAuthentication principal, @PathVariable UUID id) {
        return service.changeStatus(principal.tenantId(), id, principal, UserStatus.PENDING_INVITATION);
    }

    @PostMapping("/{id}/reset-password")
    @Audited(action = "Password Reset", category = "USER_MANAGEMENT", entityType = "User")
    public BulkResult resetPassword(@AuthenticationPrincipal JwtAuthentication principal, @PathVariable UUID id) {
        return service.bulk(principal.tenantId(), principal, new BulkUserRequest(BulkAction.RESET_PASSWORD, List.of(id), null));
    }

    @DeleteMapping("/{id}")
    @Audited(action = "User Deleted", category = "USER_MANAGEMENT", entityType = "User")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal JwtAuthentication principal, @PathVariable UUID id) {
        service.delete(principal.tenantId(), id, principal);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/bulk")
    @Audited(action = "Bulk Actions", category = "USER_MANAGEMENT", entityType = "User")
    public BulkResult bulk(@AuthenticationPrincipal JwtAuthentication principal, @Valid @RequestBody BulkUserRequest request) {
        return service.bulk(principal.tenantId(), principal, request);
    }

    @GetMapping("/export")
    @Audited(action = "Exports", category = "USER_MANAGEMENT", entityType = "User")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal JwtAuthentication principal,
                                         @RequestParam(required = false) String format,
                                         @RequestParam(required = false) String search,
                                         @RequestParam(required = false) UserRole role,
                                         @RequestParam(required = false) UserStatus status,
                                         @RequestParam(required = false) Boolean emailVerified,
                                         @RequestParam(required = false) Boolean mfaEnabled,
                                         @RequestParam(required = false) String organization) {
        ExportedUsers export = service.export(principal.tenantId(), new UserFilter(search, role, status, emailVerified, mfaEnabled, organization, null, null, null, null), format);
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + export.fileName() + "\"")
            .header(HttpHeaders.CONTENT_TYPE, export.contentType())
            .body(export.bytes());
    }

    @GetMapping("/{id}/activity")
    public List<UserActivityResponse> activity(@AuthenticationPrincipal JwtAuthentication principal, @PathVariable UUID id) {
        return service.activity(principal.tenantId(), id);
    }

    @GetMapping("/{id}/sessions")
    public List<UserSessionResponse> sessions(@AuthenticationPrincipal JwtAuthentication principal, @PathVariable UUID id) {
        return service.sessions(principal.tenantId(), id);
    }
}
