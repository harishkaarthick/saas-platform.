package com.saas.platform.billing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Optional<Invoice> findByStripeInvoiceId(String stripeInvoiceId);

    Page<Invoice> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    Page<Invoice> findByTenantIdAndStatusOrderByCreatedAtDesc(String tenantId, String status, Pageable pageable);
}
