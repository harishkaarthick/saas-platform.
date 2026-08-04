package com.saas.platform.account;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MembershipRepository extends JpaRepository<Membership, UUID> {
    @EntityGraph(attributePaths = {"account", "tenant", "user"})
    List<Membership> findByAccountId(UUID accountId);

    @EntityGraph(attributePaths = {"account", "tenant", "user"})
    Optional<Membership> findByAccountIdAndTenantId(UUID accountId, String tenantId);

    boolean existsByAccountIdAndTenantId(UUID accountId, String tenantId);
    boolean existsByAccountIdAndTenantIdAndStatus(UUID accountId, String tenantId, String status);

    @EntityGraph(attributePaths = {"account", "tenant", "user"})
    List<Membership> findByTenantIdAndStatus(String tenantId, String status);

    long countByTenantIdAndStatus(String tenantId, String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"account", "tenant", "user"})
    Optional<Membership> findWithLockByAccountIdAndTenantId(UUID accountId, String tenantId);

    long countByAccountId(UUID accountId);

    @EntityGraph(attributePaths = {"account", "tenant", "user"})
    Optional<Membership> findByUserId(UUID userId);

    @org.springframework.data.jpa.repository.Query("select count(m) from Membership m where m.tenant.id = :tenantId and m.status = 'ACTIVE'")
    long countActiveByTenantId(String tenantId);
}
