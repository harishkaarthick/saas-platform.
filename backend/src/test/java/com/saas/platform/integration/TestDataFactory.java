package com.saas.platform.integration;

import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.auth.AuthController;
import com.saas.platform.billing.Subscription;
import com.saas.platform.billing.SubscriptionRepository;
import com.saas.platform.billing.SubscriptionStatus;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantRepository;
import com.saas.platform.user.User;
import com.saas.platform.user.UserRepository;
import com.saas.platform.user.UserRole;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Component
public class TestDataFactory {
    private final AccountRepository accountRepository;
    private final MembershipRepository membershipRepository;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final PasswordEncoder passwordEncoder;

    public TestDataFactory(AccountRepository accountRepository,
                           MembershipRepository membershipRepository,
                           TenantRepository tenantRepository,
                           UserRepository userRepository,
                           SubscriptionRepository subscriptionRepository,
                           PasswordEncoder passwordEncoder) {
        this.accountRepository = accountRepository;
        this.membershipRepository = membershipRepository;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public Membership owner(String tenantId) {
        return membership(tenantId, "owner-" + UUID.randomUUID() + "@example.test", UserRole.OWNER);
    }

    @Transactional
    public Membership admin(String tenantId) {
        return membership(tenantId, "admin-" + UUID.randomUUID() + "@example.test", UserRole.ADMIN);
    }

    @Transactional
    public Membership member(String tenantId) {
        return membership(tenantId, "member-" + UUID.randomUUID() + "@example.test", UserRole.USER);
    }

    @Transactional
    public Membership membership(String tenantId, String email, UserRole role) {
        Tenant tenant = tenantRepository.findById(tenantId).orElseGet(() ->
                tenantRepository.save(new Tenant(tenantId, "Workspace " + tenantId, "STARTER")));

        Account account = new Account();
        account.setEmail(email.toLowerCase(Locale.ROOT));
        account.setPasswordHash(passwordEncoder.encode("Password123!"));
        account.setEmailVerified(true);
        account = accountRepository.save(account);

        User user = userRepository.save(AuthController.buildShadowUser(account, tenant, role));

        Membership membership = new Membership();
        membership.setAccount(account);
        membership.setTenant(tenant);
        membership.setUser(user);
        membership.setRole(role);
        return membershipRepository.save(membership);
    }

    @Transactional
    public Membership addMembership(Account account, String tenantId, UserRole role) {
        Tenant tenant = tenantRepository.findById(tenantId).orElseGet(() ->
                tenantRepository.save(new Tenant(tenantId, "Workspace " + tenantId, "STARTER")));
        User user = userRepository.save(AuthController.buildShadowUser(account, tenant, role));

        Membership membership = new Membership();
        membership.setAccount(account);
        membership.setTenant(tenant);
        membership.setUser(user);
        membership.setRole(role);
        return membershipRepository.save(membership);
    }

    @Transactional
    public Subscription subscription(Membership owner, SubscriptionStatus status) {
        Subscription subscription = new Subscription();
        subscription.setTenant(owner.getTenant());
        subscription.setStripeCustomerId("cus_" + UUID.randomUUID().toString().replace("-", ""));
        subscription.setStripeSubscriptionId("sub_" + UUID.randomUUID().toString().replace("-", ""));
        subscription.setPlan("GROWTH");
        subscription.setStatus(status);
        subscription.setBillingInterval("MONTHLY");
        subscription.setCurrentPeriodStart(Instant.now().minusSeconds(3600));
        subscription.setCurrentPeriodEnd(Instant.now().plusSeconds(86400));
        return subscriptionRepository.save(subscription);
    }
}
