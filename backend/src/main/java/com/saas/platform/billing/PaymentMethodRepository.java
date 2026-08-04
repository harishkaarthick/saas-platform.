package com.saas.platform.billing;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentMethodRepository extends JpaRepository<PaymentMethodRecord, UUID> {
    List<PaymentMethodRecord> findByTenantIdAndRemovedAtIsNullOrderByIsDefaultDescCreatedAtDesc(String tenantId);

    Optional<PaymentMethodRecord> findByStripePaymentMethodId(String stripePaymentMethodId);
}
