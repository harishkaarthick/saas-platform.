package com.saas.platform.audit;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID>, JpaSpecificationExecutor<AuditLog> {
    long countByTenantIdAndCreatedAtGreaterThanEqual(String tenantId, Instant from);
    long countByTenantIdAndStatusAndCreatedAtGreaterThanEqual(String tenantId, String status, Instant from);

    @Query("""
        SELECT COALESCE(a.actorName, 'System'), COALESCE(a.actorEmail, ''), a.actorId, COUNT(a)
        FROM AuditLog a
        WHERE a.tenantId = :tenantId AND a.createdAt >= :from
        GROUP BY a.actorId, a.actorName, a.actorEmail
        ORDER BY COUNT(a) DESC
        """)
    List<Object[]> mostActiveUsers(String tenantId, Instant from);

    @Query("""
        SELECT COALESCE(a.action, 'UNKNOWN'), COUNT(a)
        FROM AuditLog a
        WHERE a.tenantId = :tenantId AND a.createdAt >= :from
        GROUP BY a.action
        ORDER BY COUNT(a) DESC
        """)
    List<Object[]> topActions(String tenantId, Instant from);

    @Query("""
        SELECT COALESCE(a.category, 'GENERAL'), COUNT(a)
        FROM AuditLog a
        WHERE a.tenantId = :tenantId AND a.createdAt >= :from
        GROUP BY a.category
        ORDER BY COUNT(a) DESC
        """)
    List<Object[]> actionsByCategory(String tenantId, Instant from);

    @org.springframework.data.jpa.repository.Query("select count(a) from AuditLog a where a.tenantId = :tenantId and a.createdAt >= :since")
    long countByTenantIdAndCreatedAtAfter(String tenantId, java.time.Instant since);
}
