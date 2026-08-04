package com.saas.platform.tenant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TenantRepository extends JpaRepository<Tenant, String> {

    // Added: billing webhook handlers (StripeWebhookService, InvoiceSyncService) need to resolve a
    // tenant from a Stripe customer id on every webhook delivery. Without this indexed lookup they
    // were doing findAll().stream().filter(...) - a full table scan per webhook call.
    Optional<Tenant> findByStripeCustomerId(String stripeCustomerId);
}