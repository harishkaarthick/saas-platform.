package com.saas.platform.attachment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AttachmentRepository extends JpaRepository<Attachment, UUID> {
    List<Attachment> findByTicketIdOrderByCreatedAtAsc(UUID ticketId);

    @Query("SELECT a FROM Attachment a WHERE a.id = :id AND a.tenant.id = :tenantId")
    Optional<Attachment> findByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") String tenantId);

    @org.springframework.data.jpa.repository.Query("select coalesce(sum(a.fileSize),0) from Attachment a where a.tenant.id = :tenantId")
    long sumFileSizeByTenantId(String tenantId);

    @org.springframework.data.jpa.repository.Query("select count(a) from Attachment a where a.tenant.id = :tenantId")
    long countByTenantId(String tenantId);
}
