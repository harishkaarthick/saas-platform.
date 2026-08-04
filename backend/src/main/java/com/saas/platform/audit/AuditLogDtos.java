package com.saas.platform.audit;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AuditLogDtos {
    private AuditLogDtos() {}

    public record AuditLogResponse(
        UUID id,
        String tenantId,
        UUID actorId,
        UUID userId,
        String actorName,
        String actorEmail,
        String actorRole,
        String action,
        String category,
        String entityType,
        String entityId,
        String entityName,
        String endpoint,
        String httpMethod,
        String requestId,
        String ipAddress,
        String userAgent,
        String browser,
        String operatingSystem,
        String deviceType,
        String oldValue,
        String newValue,
        String metadata,
        String status,
        String failureReason,
        Long executionTime,
        Instant createdAt
    ) {
        static AuditLogResponse from(AuditLog log) {
            return new AuditLogResponse(
                log.getId(), log.getTenantId(), log.getActorId(), log.getActorId(), log.getActorName(),
                log.getActorEmail(), log.getActorRole(), log.getAction(), log.getCategory(), log.getEntityType(),
                log.getEntityId(), log.getEntityName(), log.getEndpoint(), log.getHttpMethod(), log.getRequestId(),
                log.getIpAddress(), log.getUserAgent(), log.getBrowser(), log.getOperatingSystem(),
                log.getDeviceType(), log.getOldValue(), log.getNewValue(), log.getMetadata(), log.getStatus(),
                log.getFailureReason(), log.getExecutionTime(), log.getCreatedAt()
            );
        }
    }

    public record TimelineBucket(String key, Instant date, long count, String mostCommonAction) {}
    public record NameCount(String name, long count) {}
    public record ActorCount(UUID actorId, String actorName, String actorEmail, long count) {}
    public record ActivityPoint(String day, long total, long success, long failed) {}
    public record AuditStatistics(
        long todaysActions,
        long failedActions,
        List<ActorCount> mostActiveUsers,
        List<NameCount> topActions,
        List<ActivityPoint> activityGraph,
        List<NameCount> actionsByCategory,
        long securityAlerts
    ) {}
}
