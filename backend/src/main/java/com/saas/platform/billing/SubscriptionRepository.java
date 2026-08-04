package com.saas.platform.billing;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {
    Optional<Subscription> findByTenantId(String tenantId);

    Optional<Subscription> findByStripeSubscriptionId(String stripeSubscriptionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Subscription s where s.stripeSubscriptionId = :stripeSubscriptionId")
    Optional<Subscription> findWithLockByStripeSubscriptionId(String stripeSubscriptionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Subscription s where s.tenant.id = :tenantId")
    Optional<Subscription> findWithLockByTenantId(String tenantId);

    // Used by the dunning scheduler to lock workspaces whose grace period has elapsed.
    List<Subscription> findByStatusInAndGracePeriodEndBefore(List<SubscriptionStatus> statuses, Instant now);

    List<Subscription> findByCancelAtPeriodEndTrueAndCurrentPeriodEndBefore(Instant now);

    List<Subscription> findByPendingPlanIsNotNullAndPendingPlanEffectiveAtBefore(Instant now);

    // Bounded window (not just "before X") plus trialWarningSentAt IS NULL so the daily job
    // sends the warning exactly once per trial instead of once per day for every day the trial
    // is within the window, and never fires for trials that already ended in the past.
    List<Subscription> findByStatusAndTrialEndBetweenAndTrialWarningSentAtIsNull(
            SubscriptionStatus status, Instant windowStart, Instant windowEnd);
}