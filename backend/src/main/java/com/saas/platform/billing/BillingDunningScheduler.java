package com.saas.platform.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Part 6/7 - Payment Failure Handling & Subscription Cancellation.
 * Runs the time-based transitions that Stripe webhooks alone can't drive:
 *  - PAST_DUE/UNPAID workspaces whose grace period has elapsed get force-downgraded to Free.
 *  - Subscriptions marked cancel_at_period_end that have crossed their period end become CANCELED, then EXPIRED.
 *  - Scheduled (end-of-period) plan downgrades are applied.
 */
@Component
public class BillingDunningScheduler {
    private static final Logger log = LoggerFactory.getLogger(BillingDunningScheduler.class);

    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionLifecycleService lifecycleService;
    private final BillingNotificationService billingNotificationService;

    public BillingDunningScheduler(SubscriptionRepository subscriptionRepository,
                                    SubscriptionLifecycleService lifecycleService,
                                    BillingNotificationService billingNotificationService) {
        this.subscriptionRepository = subscriptionRepository;
        this.lifecycleService = lifecycleService;
        this.billingNotificationService = billingNotificationService;
    }

    @Scheduled(cron = "0 */15 * * * *") // every 15 minutes
    @Transactional
    public void enforceGracePeriodExpiry() {
        Instant now = Instant.now();
        List<Subscription> expired = subscriptionRepository.findByStatusInAndGracePeriodEndBefore(
                List.of(SubscriptionStatus.PAST_DUE, SubscriptionStatus.UNPAID), now);
        for (Subscription subscription : expired) {
            log.info("Grace period elapsed for tenant={} sub={}, downgrading to Free",
                    subscription.getTenant().getId(), subscription.getStripeSubscriptionId());
            lifecycleService.transition(subscription, SubscriptionStatus.EXPIRED, "grace-period-elapsed");
            subscription.setPlan("FREE");
            subscription.setGracePeriodEnd(null);
            subscriptionRepository.save(subscription);
            billingNotificationService.workspaceDowngraded(subscription.getTenant());
        }
    }

    @Scheduled(cron = "0 0/30 * * * *") // every 30 minutes
    @Transactional
    public void finalizeScheduledCancellations() {
        Instant now = Instant.now();
        List<Subscription> due = subscriptionRepository.findByCancelAtPeriodEndTrueAndCurrentPeriodEndBefore(now);
        for (Subscription subscription : due) {
            lifecycleService.transition(subscription, SubscriptionStatus.CANCELED, "cancel-at-period-end-reached");
            lifecycleService.transition(subscription, SubscriptionStatus.EXPIRED, "cancel-at-period-end-finalize");
            subscription.setPlan("FREE");
            subscription.setCancelAtPeriodEnd(false);
            subscriptionRepository.save(subscription);
        }
        if (!due.isEmpty()) log.info("Finalized {} scheduled cancellations", due.size());
    }

    @Scheduled(cron = "0 0/30 * * * *") // every 30 minutes
    @Transactional
    public void applyScheduledDowngrades() {
        Instant now = Instant.now();
        List<Subscription> due = subscriptionRepository.findByPendingPlanIsNotNullAndPendingPlanEffectiveAtBefore(now);
        for (Subscription subscription : due) {
            log.info("Applying scheduled downgrade for tenant={} to plan={}",
                    subscription.getTenant().getId(), subscription.getPendingPlan());
            subscription.setPlan(subscription.getPendingPlan());
            subscription.setPendingPlan(null);
            subscription.setPendingPlanEffectiveAt(null);
            subscriptionRepository.save(subscription);
        }
    }

    @Scheduled(cron = "0 0 9 * * *") // daily at 09:00
    @Transactional
    public void warnTrialsEndingSoon() {
        Instant now = Instant.now();
        Instant in3Days = now.plusSeconds(3 * 24 * 3600);
        // Bounded window (now..now+3d) + trialWarningSentAt IS NULL: fires once per trial, never
        // for trials whose end already passed. See V17__billing_webhook_fixes.sql.
        List<Subscription> endingSoon = subscriptionRepository
                .findByStatusAndTrialEndBetweenAndTrialWarningSentAtIsNull(SubscriptionStatus.TRIAL, now, in3Days);
        for (Subscription subscription : endingSoon) {
            billingNotificationService.trialEnding(subscription.getTenant(), subscription.getTrialEnd().toString());
            subscription.setTrialWarningSentAt(now);
            subscriptionRepository.save(subscription);
        }
        if (!endingSoon.isEmpty()) log.info("Sent trial-ending warnings for {} subscriptions", endingSoon.size());
    }
}