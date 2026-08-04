package com.saas.platform.ai;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface AiJobRepository extends JpaRepository<AiJob, UUID> {

    @org.springframework.data.jpa.repository.Query("select count(j) from AiJob j where j.tenant.id = :tenantId")
    long countByTenantId(String tenantId);
}
