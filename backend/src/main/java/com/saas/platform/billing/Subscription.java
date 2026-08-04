package com.saas.platform.billing;

import com.saas.platform.tenant.Tenant;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "subscriptions")
@Filter(name = "tenantFilter", condition = "tenant_id = :tenantId")
public class Subscription {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Column(name = "stripe_subscription_id")
    private String stripeSubscriptionId;

    @Column(name = "stripe_customer_id")
    private String stripeCustomerId;

    @Column(name = "plan", nullable = false)
    private String plan;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private SubscriptionStatus status = SubscriptionStatus.TRIAL;

    @Column(name = "billing_interval", nullable = false)
    private String billingInterval = "MONTHLY";

    @Column(name = "current_period_start")
    private Instant currentPeriodStart;

    @Column(name = "current_period_end")
    private Instant currentPeriodEnd;

    @Column(name = "trial_end")
    private Instant trialEnd;

    @Column(name = "trial_warning_sent_at")
    private Instant trialWarningSentAt;

    @Column(name = "cancel_at_period_end", nullable = false)
    private boolean cancelAtPeriodEnd = false;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "past_due_since")
    private Instant pastDueSince;

    @Column(name = "grace_period_end")
    private Instant gracePeriodEnd;

    @Column(name = "pending_plan")
    private String pendingPlan;

    @Column(name = "pending_plan_effective_at")
    private Instant pendingPlanEffectiveAt;

    @Column(name = "default_payment_method_id")
    private String defaultPaymentMethodId;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public String getStripeSubscriptionId() { return stripeSubscriptionId; }
    public void setStripeSubscriptionId(String stripeSubscriptionId) { this.stripeSubscriptionId = stripeSubscriptionId; }
    public String getStripeCustomerId() { return stripeCustomerId; }
    public void setStripeCustomerId(String stripeCustomerId) { this.stripeCustomerId = stripeCustomerId; }
    public String getPlan() { return plan; }
    public void setPlan(String plan) { this.plan = plan; }
    public SubscriptionStatus getStatus() { return status; }
    public void setStatus(SubscriptionStatus status) { this.status = status; this.updatedAt = Instant.now(); }
    public String getBillingInterval() { return billingInterval; }
    public void setBillingInterval(String billingInterval) { this.billingInterval = billingInterval; }
    public Instant getCurrentPeriodStart() { return currentPeriodStart; }
    public void setCurrentPeriodStart(Instant currentPeriodStart) { this.currentPeriodStart = currentPeriodStart; }
    public Instant getCurrentPeriodEnd() { return currentPeriodEnd; }
    public void setCurrentPeriodEnd(Instant currentPeriodEnd) { this.currentPeriodEnd = currentPeriodEnd; }
    public Instant getTrialEnd() { return trialEnd; }
    public void setTrialEnd(Instant trialEnd) { this.trialEnd = trialEnd; }
    public Instant getTrialWarningSentAt() { return trialWarningSentAt; }
    public void setTrialWarningSentAt(Instant trialWarningSentAt) { this.trialWarningSentAt = trialWarningSentAt; }
    public boolean isCancelAtPeriodEnd() { return cancelAtPeriodEnd; }
    public void setCancelAtPeriodEnd(boolean cancelAtPeriodEnd) { this.cancelAtPeriodEnd = cancelAtPeriodEnd; }
    public Instant getCanceledAt() { return canceledAt; }
    public void setCanceledAt(Instant canceledAt) { this.canceledAt = canceledAt; }
    public Instant getEndedAt() { return endedAt; }
    public void setEndedAt(Instant endedAt) { this.endedAt = endedAt; }
    public Instant getPastDueSince() { return pastDueSince; }
    public void setPastDueSince(Instant pastDueSince) { this.pastDueSince = pastDueSince; }
    public Instant getGracePeriodEnd() { return gracePeriodEnd; }
    public void setGracePeriodEnd(Instant gracePeriodEnd) { this.gracePeriodEnd = gracePeriodEnd; }
    public String getPendingPlan() { return pendingPlan; }
    public void setPendingPlan(String pendingPlan) { this.pendingPlan = pendingPlan; }
    public Instant getPendingPlanEffectiveAt() { return pendingPlanEffectiveAt; }
    public void setPendingPlanEffectiveAt(Instant pendingPlanEffectiveAt) { this.pendingPlanEffectiveAt = pendingPlanEffectiveAt; }
    public String getDefaultPaymentMethodId() { return defaultPaymentMethodId; }
    public void setDefaultPaymentMethodId(String defaultPaymentMethodId) { this.defaultPaymentMethodId = defaultPaymentMethodId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void touch() { this.updatedAt = Instant.now(); }
}
