package com.saas.platform.billing;

import com.saas.platform.notification.NotificationService;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.user.User;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.user.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * Part 11 - Notifications.
 * Resolves the workspace owner(s) and sends the billing lifecycle emails through
 * the existing NotificationService (in-app notification row + SimpleMailMessage).
 */
@Service
public class BillingNotificationService {
    private static final Logger log = LoggerFactory.getLogger(BillingNotificationService.class);

    private final NotificationService notificationService;
    private final MembershipRepository membershipRepository;

    public BillingNotificationService(NotificationService notificationService, MembershipRepository membershipRepository) {
        this.notificationService = notificationService;
        this.membershipRepository = membershipRepository;
    }

    private List<User> owners(Tenant tenant) {
        List<Membership> memberships = membershipRepository.findByTenantIdAndStatus(tenant.getId(), "ACTIVE");
        return memberships.stream()
                .filter(m -> m.getRole() == UserRole.OWNER)
                .map(Membership::getUser)
                .toList();
    }

    private void notifyOwners(Tenant tenant, String title, String body) {
        List<User> owners = owners(tenant);
        if (owners.isEmpty()) {
            log.warn("No workspace owner found to notify for tenant={} ({})", tenant.getId(), title);
            return;
        }
        for (User owner : owners) {
            try {
                notificationService.notifyUser(owner, title, body, true);
            } catch (Exception e) {
                log.error("Failed to send billing notification '{}' to owner {} of tenant {}", title, owner.getEmail(), tenant.getId(), e);
            }
        }
    }

    public static String formatMoney(long minorUnits, String currency) {
        return String.format("%s %.2f", currency == null ? "USD" : currency.toUpperCase(), minorUnits / 100.0);
    }

    public void paymentSucceeded(Tenant tenant, long amount, String currency) {
        notifyOwners(tenant, "Payment received",
                "We received your payment of " + formatMoney(amount, currency) + ". Thanks for staying with us!");
    }

    public void paymentFailed(Tenant tenant, long amount, String currency, int attemptCount) {
        notifyOwners(tenant, "Payment failed",
                "Your payment of " + formatMoney(amount, currency) + " failed (attempt " + attemptCount + "). " +
                "Please update your payment method to avoid service interruption.");
    }

    public void paymentRecovered(Tenant tenant) {
        notifyOwners(tenant, "Payment recovered",
                "Your payment succeeded and your subscription is active again. Thank you.");
    }

    public void upcomingRenewal(Tenant tenant, BigDecimal amount, String currency, String renewalDate) {
        notifyOwners(tenant, "Upcoming renewal",
                "Your subscription renews on " + renewalDate + " for " + currency + " " + amount + ".");
    }

    public void trialEnding(Tenant tenant, String trialEndDate) {
        notifyOwners(tenant, "Your trial is ending soon",
                "Your free trial ends on " + trialEndDate + ". Add a payment method to keep your workspace active.");
    }

    public void subscriptionCancelled(Tenant tenant, boolean immediate) {
        notifyOwners(tenant, "Subscription cancelled",
                immediate
                        ? "Your subscription has been cancelled immediately."
                        : "Your subscription will be cancelled at the end of the current billing period.");
    }

    public void invoiceGenerated(Tenant tenant, String invoiceNumber, long amount, String currency) {
        notifyOwners(tenant, "New invoice available",
                "Invoice " + invoiceNumber + " for " + formatMoney(amount, currency) + " is now available in your billing history.");
    }

    public void gracePeriodWarning(Tenant tenant, String lockDate) {
        notifyOwners(tenant, "Action required: payment past due",
                "Your workspace will be downgraded to the Free plan on " + lockDate + " unless payment succeeds.");
    }

    public void workspaceDowngraded(Tenant tenant) {
        notifyOwners(tenant, "Workspace downgraded",
                "Your workspace has been downgraded to the Free plan after an unresolved payment issue.");
    }
}
