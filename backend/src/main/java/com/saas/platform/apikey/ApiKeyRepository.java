package com.saas.platform.apikey;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {
    boolean existsByTenantIdAndName(String tenantId, String name);
    List<ApiKey> findByTenantIdAndRevokedFalse(String tenantId);
    Optional<ApiKey> findByIdAndTenantId(UUID id, String tenantId);

    @Query("SELECT k FROM ApiKey k WHERE k.revoked = false AND (k.expiresAt IS NULL OR k.expiresAt > :now)")
    List<ApiKey> findActiveKeys(Instant now);

    @org.springframework.data.jpa.repository.Query("select count(k) from ApiKey k where k.tenant.id = :tenantId")
    long countByTenantId(String tenantId);
}
