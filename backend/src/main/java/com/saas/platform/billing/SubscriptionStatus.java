package com.saas.platform.billing;

import java.util.Set;

/**
 * Fixed subscription lifecycle vocabulary. Transitions are enforced in
 * {@link SubscriptionLifecycleService#transition}; do not set status directly
 * on the entity from controllers or webhook handlers.
 */
public enum SubscriptionStatus {
    TRIAL,
    ACTIVE,
    PAST_DUE,
    UNPAID,
    CANCELED,
    EXPIRED;

    /** Valid target states from this state. Used to guard against invalid/duplicate webhook transitions. */
    public boolean canTransitionTo(SubscriptionStatus target) {
        if (this == target) return true; // idempotent re-application of the same event
        return switch (this) {
            case TRIAL -> target == ACTIVE || target == CANCELED || target == EXPIRED;
            case ACTIVE -> Set.of(PAST_DUE, CANCELED, UNPAID).contains(target);
            case PAST_DUE -> Set.of(ACTIVE, UNPAID, CANCELED, EXPIRED).contains(target);
            case UNPAID -> Set.of(ACTIVE, CANCELED, EXPIRED).contains(target);
            case CANCELED -> target == EXPIRED;
            case EXPIRED -> false;
        };
    }

    /** Premium features should be considered unavailable in these states. */
    public boolean isSuspended() {
        return this == UNPAID || this == CANCELED || this == EXPIRED;
    }
}
