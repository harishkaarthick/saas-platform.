package com.saas.platform.ticket;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;
import java.time.Instant;

@Repository
public interface TicketRepository extends JpaRepository<Ticket, UUID> {

    @Query("SELECT t FROM Ticket t WHERE t.tenant.id = :tenantId AND t.deletedAt IS NULL")
    Page<Ticket> findByTenantId(@Param("tenantId") String tenantId, Pageable pageable);

    @Query("SELECT t FROM Ticket t WHERE t.tenant.id = :tenantId AND t.id = :id AND t.deletedAt IS NULL")
    Optional<Ticket> findByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") String tenantId);

    @Query("""
        SELECT t FROM Ticket t
        LEFT JOIN t.assignedTo assignedUser
        WHERE t.tenant.id = :tenantId
          AND t.deletedAt IS NULL
          AND (CAST(:status AS string) IS NULL OR t.status = :status)
          AND (CAST(:priority AS string) IS NULL OR t.priority = :priority)
          AND (CAST(:assignedTo AS string) IS NULL OR assignedUser.id = :assignedTo)
          AND (CAST(:category AS string) IS NULL OR LOWER(COALESCE(t.category, '')) = LOWER(CAST(:category AS string)))
          AND (CAST(:department AS string) IS NULL OR LOWER(COALESCE(t.department, '')) = LOWER(CAST(:department AS string)))
          AND (CAST(:organization AS string) IS NULL OR LOWER(COALESCE(t.organizationName, '')) LIKE LOWER(CONCAT('%', CAST(:organization AS string), '%')))
          AND (CAST(:hasAttachment AS string) IS NULL OR (:hasAttachment = true AND t.attachmentCount > 0) OR (:hasAttachment = false AND t.attachmentCount = 0))
          AND (CAST(:overdue AS string) IS NULL OR (:overdue = true AND (t.responseDueAt < CURRENT_TIMESTAMP OR t.resolutionDueAt < CURRENT_TIMESTAMP))
               OR (:overdue = false AND (t.responseDueAt IS NULL OR t.responseDueAt >= CURRENT_TIMESTAMP) AND (t.resolutionDueAt IS NULL OR t.resolutionDueAt >= CURRENT_TIMESTAMP)))
          AND (CAST(:from AS string) IS NULL OR t.createdAt >= :from)
          AND (CAST(:to AS string) IS NULL OR t.createdAt <= :to)
          AND (CAST(:q AS string) IS NULL OR LOWER(t.title) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR LOWER(COALESCE(t.customerName, '')) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR LOWER(COALESCE(t.customerEmail, '')) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR LOWER(COALESCE(t.category, '')) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR LOWER(COALESCE(assignedUser.email, '')) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR LOWER(COALESCE(t.tags, '')) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR CAST(t.id AS string) LIKE CONCAT('%', CAST(:q AS string), '%'))
        """)
    Page<Ticket> search(
        @Param("tenantId") String tenantId,
        @Param("q") String q,
        @Param("status") TicketStatus status,
        @Param("priority") TicketPriority priority,
        @Param("assignedTo") UUID assignedTo,
        @Param("category") String category,
        @Param("department") String department,
        @Param("organization") String organization,
        @Param("hasAttachment") Boolean hasAttachment,
        @Param("overdue") Boolean overdue,
        @Param("from") Instant from,
        @Param("to") Instant to,
        Pageable pageable);

    long countByAssignedToIdAndTenantIdAndDeletedAtIsNullAndStatusNot(UUID assignedTo, String tenantId, TicketStatus status);

    @Modifying
    @Query(value = "UPDATE tickets SET status = :status, updated_at = NOW() WHERE id = :id AND tenant_id = :tenantId", nativeQuery = true)
    int updateStatus(@Param("id") UUID id, @Param("tenantId") String tenantId, @Param("status") String status);

    @org.springframework.data.jpa.repository.Query("select count(t) from Ticket t where t.tenant.id = :tenantId")
    long countByTenantId(String tenantId);
}
