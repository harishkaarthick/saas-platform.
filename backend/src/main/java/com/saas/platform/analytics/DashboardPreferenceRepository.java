package com.saas.platform.analytics;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface DashboardPreferenceRepository extends JpaRepository<DashboardPreference, UUID> {
    Optional<DashboardPreference> findByTenantIdAndUserId(String tenantId, UUID userId);
    void deleteByTenantIdAndUserId(String tenantId, UUID userId);
}
