package com.saas.platform.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {
    Optional<User> findByTenantIdAndEmailIgnoreCase(String tenantId, String email);
    boolean existsByTenantIdAndEmailIgnoreCase(String tenantId, String email);
    boolean existsByTenantIdAndEmailIgnoreCaseAndStatusNot(String tenantId, String email, UserStatus status);
    List<User> findByTenantId(String tenantId);
    List<User> findByTenantIdAndStatus(String tenantId, UserStatus status);
    long countByTenantIdAndStatus(String tenantId, UserStatus status);
    long countByTenantIdAndRole(String tenantId, UserRole role);
}
