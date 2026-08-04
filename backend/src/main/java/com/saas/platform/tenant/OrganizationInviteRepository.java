package com.saas.platform.tenant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OrganizationInviteRepository extends JpaRepository<OrganizationInvite, UUID> {
    List<OrganizationInvite> findByTenantId(String tenantId);
    List<OrganizationInvite> findByTenantIdAndStatus(String tenantId, String status);
    List<OrganizationInvite> findByTenantIdAndStatusIn(String tenantId, List<String> statuses);
    Optional<OrganizationInvite> findByTenantIdAndEmailIgnoreCaseAndStatus(String tenantId, String email, String status);
    boolean existsByTenantIdAndEmailIgnoreCaseAndStatus(String tenantId, String email, String status);
    List<OrganizationInvite> findByTenantIdAndEmailIgnoreCaseAndStatusIn(String tenantId, String email, List<String> statuses);
    Optional<OrganizationInvite> findByToken(String token);
    Optional<OrganizationInvite> findByHashedToken(String hashedToken);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select invite from OrganizationInvite invite where invite.hashedToken = :hashedToken")
    Optional<OrganizationInvite> findWithLockByHashedToken(String hashedToken);
}
