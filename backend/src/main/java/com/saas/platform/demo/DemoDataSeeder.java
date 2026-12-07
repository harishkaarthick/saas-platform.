package com.saas.platform.demo;

import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.ai.AiJob;
import com.saas.platform.ai.AiJobRepository;
import com.saas.platform.ai.AiJobStatus;
import com.saas.platform.apikey.ApiKeyService;
import com.saas.platform.billing.Invoice;
import com.saas.platform.billing.InvoiceRepository;
import com.saas.platform.billing.Subscription;
import com.saas.platform.billing.SubscriptionRepository;
import com.saas.platform.billing.SubscriptionStatus;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantContext;
import com.saas.platform.tenant.TenantRepository;
import com.saas.platform.ticket.*;
import com.saas.platform.user.User;
import com.saas.platform.user.UserRepository;
import com.saas.platform.user.UserRole;
import com.saas.platform.user.UserStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Component
@Profile("!prod & (dev | demo)")
public class DemoDataSeeder implements CommandLineRunner {
    public static final String TENANT_ID = "support-demo";
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private final TenantRepository tenants;
    private final AccountRepository accounts;
    private final MembershipRepository memberships;
    private final UserRepository users;
    private final TicketService ticketService;
    private final SubscriptionRepository subscriptions;
    private final InvoiceRepository invoices;
    private final ApiKeyService apiKeys;
    private final AiJobRepository aiJobs;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;

    public DemoDataSeeder(TenantRepository tenants, AccountRepository accounts, MembershipRepository memberships,
                          UserRepository users, TicketService ticketService, SubscriptionRepository subscriptions,
                          InvoiceRepository invoices, ApiKeyService apiKeys, AiJobRepository aiJobs,
                          PasswordEncoder passwordEncoder, DataSource dataSource) {
        this.tenants = tenants; this.accounts = accounts; this.memberships = memberships; this.users = users;
        this.ticketService = ticketService; this.subscriptions = subscriptions; this.invoices = invoices;
        this.apiKeys = apiKeys; this.aiJobs = aiJobs; this.passwordEncoder = passwordEncoder;
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (tenants.existsById(TENANT_ID)) {
            log.info("Demo workspace already exists; skipping demo seed.");
            return;
        }
        Tenant tenant = tenants.save(new Tenant(TENANT_ID, "Support Demo", "FREE"));
        List<User> team = createTeam(tenant);
        try {
            TenantContext.setCurrentTenant(TENANT_ID);
            seedTickets(tenant, team);
            seedBilling(tenant);
            seedApiUsage(tenant, team.get(0));
            seedAudit(tenant, team);
            seedAiJobs(tenant);
        } finally {
            TenantContext.clear();
        }
        log.info("Seeded demo workspace '{}'. Demo login: owner@demo.example.com / DemoSupport123!", TENANT_ID);
    }

    private List<User> createTeam(Tenant tenant) {
        String password = passwordEncoder.encode("DemoSupport123!");
        List<User> team = new ArrayList<>();
        String[][] data = {
                {"owner@demo.example.com", "Demo", "Owner", "OWNER"},
                {"admin@demo.example.com", "Demo", "Admin", "ADMIN"},
                {"agent@demo.example.com", "Alex", "Agent", "AGENT"},
                {"agent.two@demo.example.com", "Jamie", "Agent", "AGENT"},
                {"member@demo.example.com", "Morgan", "Member", "USER"}
        };
        for (String[] row : data) {
            Account account = new Account(); account.setEmail(row[0]); account.setPasswordHash(password);
            account.setFirstName(row[1]); account.setLastName(row[2]); account.setEmailVerified(true);
            account = accounts.save(account);
            User user = AuthControllerHelper.shadow(account, tenant, UserRole.valueOf(row[3]));
            user.setStatus(UserStatus.ACTIVE); user = users.save(user);
            Membership membership = new Membership(); membership.setAccount(account); membership.setTenant(tenant);
            membership.setUser(user); membership.setRole(UserRole.valueOf(row[3])); memberships.save(membership);
            team.add(user);
        }
        return team;
    }

    private void seedTickets(Tenant tenant, List<User> team) {
        TicketStatus[] statuses = TicketStatus.values();
        TicketPriority[] priorities = TicketPriority.values();
        for (int i = 0; i < 30; i++) {
            User actor = team.get(i % team.size());
            Ticket ticket = ticketService.createTicket(tenant, actor,
                    "Demo ticket " + (i + 1) + ": " + subjects[i % subjects.length],
                    "Customer report for " + subjects[i % subjects.length] + ". Includes reproduction steps and expected result.",
                    priorities[i % priorities.length], null, "Demo", "Support", "Customer " + (i + 1),
                    "customer" + (i + 1) + "@example.test", "Example Co.", "demo,seed");
            TicketStatus target = statuses[i % statuses.length];
            if (target == TicketStatus.ASSIGNED) ticket = ticketService.assignTicket(ticket.getId(), team.get(2), actor);
            else if (target == TicketStatus.CLOSED) {
                ticketService.updateStatus(ticket.getId(), TicketStatus.RESOLVED, actor);
                ticket = ticketService.updateStatus(ticket.getId(), TicketStatus.CLOSED, actor);
            } else if (target == TicketStatus.REOPENED) {
                ticketService.updateStatus(ticket.getId(), TicketStatus.RESOLVED, actor);
                ticket = ticketService.updateStatus(ticket.getId(), TicketStatus.REOPENED, actor);
            } else if (target != TicketStatus.NEW) ticket = ticketService.updateStatus(ticket.getId(), target, actor);
            ticketService.addMessage(ticket.getId(), actor, "Thanks, our team is reviewing this request.", TicketMessageSenderType.AGENT, false);
            if (i % 2 == 0) ticketService.addMessage(ticket.getId(), actor, "I can provide additional details if needed.", TicketMessageSenderType.CUSTOMER, false);
        }
    }

    private void seedBilling(Tenant tenant) {
        Subscription subscription = new Subscription(); subscription.setTenant(tenant); subscription.setPlan("PRO");
        subscription.setStatus(SubscriptionStatus.ACTIVE); subscription.setBillingInterval("MONTHLY");
        subscription.setStripeSubscriptionId("sub_demo_seed"); subscription.setStripeCustomerId("cus_demo_seed");
        subscription.setCurrentPeriodStart(Instant.now().minus(20, ChronoUnit.DAYS));
        subscription.setCurrentPeriodEnd(Instant.now().plus(10, ChronoUnit.DAYS));
        subscription = subscriptions.save(subscription);
        for (int month = 5; month >= 0; month--) {
            Instant paidAt = monthsAgo(month);
            Invoice invoice = new Invoice(); invoice.setTenant(tenant); invoice.setSubscription(subscription);
            invoice.setStripeInvoiceId("in_demo_" + month); invoice.setInvoiceNumber("DEMO-" + (202600 + month));
            invoice.setAmountDue(9900); invoice.setAmountPaid(9900); invoice.setCurrency("usd");
            invoice.setStatus("PAID"); invoice.setPaidAt(paidAt); invoices.save(invoice);
            jdbc.update("UPDATE invoices SET created_at=?,paid_at=? WHERE stripe_invoice_id=?", paidAt, paidAt, "in_demo_" + month);
            jdbc.update("INSERT INTO payments(tenant_id,subscription_id,amount_cents,currency,status,description,created_at) VALUES(?,?,9900,'usd','SUCCEEDED','Demo monthly subscription',?)",
                    TENANT_ID, subscription.getId(), paidAt);
        }
    }

    private void seedApiUsage(Tenant tenant, User owner) {
        ApiKeyService.ApiKeyGenerationResult key = apiKeys.generateKey(TENANT_ID, "Demo API key", owner.getId(), List.of("tickets:write", "tickets:read"), null);
        for (int i = 0; i < 48; i++) {
            Instant time = Instant.now().minus(i, ChronoUnit.DAYS);
            jdbc.update("INSERT INTO api_request_logs(tenant_id,api_key_id,user_id,endpoint,http_method,status_code,response_time_ms,created_at) VALUES(?,?,?,?,?,?,?,?)",
                    TENANT_ID, key.id(), owner.getId(), "/api/v1/tickets", "POST", i % 13 == 0 ? 400 : 201, 90 + i * 3, time);
        }
        for (int i = 0; i < 6; i++) jdbc.update("INSERT INTO usage_records(tenant_id,usage_type,quantity,recorded_at) VALUES(?,'API_CALLS',?,?)",
                TENANT_ID, (i + 1) * 100, monthsAgo(i));
    }

    private void seedAudit(Tenant tenant, List<User> team) {
        for (int i = 0; i < 18; i++) {
            User actor = team.get(i % team.size());
            jdbc.update("INSERT INTO audit_logs(tenant_id,user_id,actor_id,actor_name,actor_email,actor_role,action,category,entity_type,entity_name,status,created_at) " +
                            "VALUES(?,?,?,?,?,?,?,'DEMO','Workspace',?,'SUCCESS',?)",
                    TENANT_ID, actor.getId(), actor.getId(), actor.getFirstName() + " " + actor.getLastName(), actor.getEmail(), actor.getRole().name(),
                    i % 2 == 0 ? "TICKET_UPDATED" : "MEMBER_INVITED", "Support Demo", Instant.now().minus(i, ChronoUnit.DAYS));
        }
    }

    private void seedAiJobs(Tenant tenant) {
        for (int i = 0; i < 5; i++) {
            AiJob job = new AiJob(); job.setTenant(tenant); job.setJobType("TICKET_SUMMARY");
            job.setPrompt("Summarize recent support request " + (i + 1)); job.setResult(i == 4 ? null : "Demo summary for support request " + (i + 1));
            job.setStatus(i == 4 ? AiJobStatus.PENDING : AiJobStatus.COMPLETED); job.setTokensUsed(180 + i * 20);
            job.setCostCents(1 + i); job.setCompletedAt(i == 4 ? null : Instant.now().minus(i, ChronoUnit.DAYS)); aiJobs.save(job);
        }
    }

    private Instant monthsAgo(int months) {
        return LocalDate.now().minusMonths(months).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private static final String[] subjects = {"Login issue", "Invoice question", "Export timeout", "Webhook retry", "Account access", "Slow dashboard"};

    private static final class AuthControllerHelper {
        private static User shadow(Account account, Tenant tenant, UserRole role) {
            User user = new User(); user.setTenant(tenant); user.setEmail(account.getEmail()); user.setPasswordHash(account.getPasswordHash());
            user.setRole(role); user.setFirstName(account.getFirstName()); user.setLastName(account.getLastName()); return user;
        }
    }
}
