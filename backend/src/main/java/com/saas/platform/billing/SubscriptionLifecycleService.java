package com.saas.platform.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/**
 * Part 1 - Complete Subscription Lifecycle.
 * The single place allowed to move a Subscription between lifecycle states.
 * Webhook handlers and scheduled jobs call {@link #transition} instead of
 * calling {@code subscription.setStatus(...)} directly, so every transition is
 * validated against {@link SubscriptionStatus#canTransitionTo} and logged.
 */
@Service
public class SubscriptionLifecycleService {
    private static final Logger log = LoggerFactory.getLogger(SubscriptionLifecycleService.class);

    /** Grace period after entering PAST_DUE before the workspace is force-downgraded. */
    public static final Duration GRACE_PERIOD = Duration.ofDays(7);

    public void transition(Subscription subscription, SubscriptionStatus target, String reason) {
        SubscriptionStatus current = subscription.getStatus();
        if (!current.canTransitionTo(target)) {
            log.warn("Rejected invalid subscription transition tenant={} sub={} {} -> {} reason={}",
                    subscription.getTenant() != null ? subscription.getTenant().getId() : null,
                    subscription.getStripeSubscriptionId(), current, target, reason);
            return;
        }
        if (current == target) {
            log.debug("Idempotent re-application of status {} for sub={}", target, subscription.getStripeSubscriptionId());
        } else {
            log.info("Subscription {} transition {} -> {} reason={}", subscription.getStripeSubscriptionId(), current, target, reason);
        }
        subscription.setStatus(target);

        switch (target) {
            case PAST_DUE -> {
                if (subscription.getPastDueSince() == null) {
                    subscription.setPastDueSince(Instant.now());
                    subscription.setGracePeriodEnd(Instant.now().plus(GRACE_PERIOD));
                }
            }
            case ACTIVE -> {
                // Recovery from PAST_DUE/UNPAID: clear dunning clocks.
                subscription.setPastDueSince(null);
                subscription.setGracePeriodEnd(null);
            }
            case CANCELED -> {
                if (subscription.getCanceledAt() == null) {
                    subscription.setCanceledAt(Instant.now());
                }
            }
            case EXPIRED -> {
                if (subscription.getEndedAt() == null) {
                    subscription.setEndedAt(Instant.now());
                }
            }
            default -> { /* TRIAL, UNPAID: no side-effect fields */ }
        }
    }

    public boolean isPremiumSuspended(Subscription subscription) {
        return subscription.getStatus().isSuspended();
    }

    public boolean gracePeriodElapsed(Subscription subscription) {
        return subscription.getGracePeriodEnd() != null && Instant.now().isAfter(subscription.getGracePeriodEnd());
    }
}
