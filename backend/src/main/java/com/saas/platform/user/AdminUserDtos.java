package com.saas.platform.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AdminUserDtos {
    private AdminUserDtos() {}

    public record UserResponse(
        UUID id,
        String tenantId,
        String email,
        String firstName,
        String lastName,
        String fullName,
        String username,
        String phone,
        String organization,
        String avatarUrl,
        UserRole role,
        UserStatus status,
        boolean emailVerified,
        boolean mfaEnabled,
        String timezone,
        String language,
        String theme,
        String notificationPreferences,
        Instant lastLoginAt,
        Instant createdAt,
        Instant updatedAt,
        Instant invitedAt,
        Instant lockedAt,
        Instant suspendedAt,
        Instant deletedAt
    ) {
        public static UserResponse from(User user) {
            String fullName = ((user.getFirstName() == null ? "" : user.getFirstName()) + " " +
                (user.getLastName() == null ? "" : user.getLastName())).trim();
            return new UserResponse(
                user.getId(),
                user.getTenant().getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                fullName.isBlank() ? user.getEmail() : fullName,
                user.getUsername(),
                user.getPhone(),
                user.getOrganization(),
                user.getAvatarUrl(),
                user.getRole(),
                user.getStatus(),
                user.isEmailVerified(),
                user.isMfaEnabled(),
                user.getTimezone(),
                user.getLanguage(),
                user.getTheme(),
                user.getNotificationPreferences(),
                user.getLastLoginAt(),
                user.getCreatedAt(),
                user.getUpdatedAt(),
                user.getInvitedAt(),
                user.getLockedAt(),
                user.getSuspendedAt(),
                user.getDeletedAt()
            );
        }
    }

    public record UserDashboardResponse(
        long totalUsers,
        long activeUsers,
        long suspendedUsers,
        long pendingInvitations,
        long administrators,
        long agents,
        long owners,
        long securityAdmins,
        long usersAddedThisMonth,
        long recentlyActiveUsers,
        List<ChartPoint> userGrowth,
        List<ChartPoint> activeVsInactive,
        List<ChartPoint> usersByRole,
        List<ChartPoint> loginActivity,
        List<ChartPoint> monthlyRegistrations
    ) {}

    public record ChartPoint(String label, long value) {}

    public record CreateUserRequest(
        @Email @NotNull String email,
        @Size(max = 255) String firstName,
        @Size(max = 255) String lastName,
        @Size(max = 255) String username,
        @Pattern(regexp = "^[+0-9() .-]{0,30}$") String phone,
        @Size(max = 255) String organization,
        UserRole role,
        UserStatus status,
        Boolean emailVerified,
        Boolean mfaEnabled,
        @Size(min = 8) String password
    ) {}

    public record UpdateUserRequest(
        @Email String email,
        @Size(max = 255) String firstName,
        @Size(max = 255) String lastName,
        @Size(max = 255) String username,
        @Pattern(regexp = "^[+0-9() .-]{0,30}$") String phone,
        @Size(max = 255) String organization,
        String avatarUrl,
        String timezone,
        String language,
        String theme,
        String notificationPreferences,
        Boolean emailVerified,
        Boolean mfaEnabled
    ) {}

    public record UpdateStatusRequest(@NotNull UserStatus status) {}
    public record UpdateRoleRequest(@NotNull UserRole role) {}
    public record BulkUserRequest(@NotNull BulkAction action, @NotEmpty List<UUID> userIds, UserRole role) {}
    public record ExportedUsers(String fileName, String contentType, byte[] bytes) {}
    public record PermissionSummary(UserRole role, List<String> permissions, String description) {}
    public record UserSessionResponse(String id, String browser, String operatingSystem, String ipAddress, String country, String city,
                                      Instant timestamp, boolean success, String device, boolean currentSession) {}
    public record UserActivityResponse(String action, String category, String actorName, String actorEmail, String ipAddress, Instant createdAt) {}
    public record BulkResult(int requested, int updated, Map<String, String> skipped) {}

    public enum BulkAction {
        DELETE,
        SUSPEND,
        ACTIVATE,
        RESET_PASSWORD,
        ASSIGN_ROLE,
        EXPORT,
        INVITE
    }
}
