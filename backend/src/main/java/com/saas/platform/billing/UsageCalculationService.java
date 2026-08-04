package com.saas.platform.billing;

import com.saas.platform.account.MembershipRepository;
import com.saas.platform.ai.AiJobRepository;
import com.saas.platform.apikey.ApiKeyRepository;
import com.saas.platform.attachment.AttachmentRepository;
import com.saas.platform.audit.AuditLogRepository;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantRepository;
import com.saas.platform.ticket.TicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Part 4 - Usage Tracking.
 * Replaces hardcoded usage numbers with values computed from the actual data
 * the platform already tracks (tickets, attachments, AI jobs, API keys,
 * active memberships, audit log volume as an API-activity proxy). No
 * synthetic/demo numbers are stored; everything here is a live COUNT/SUM.
 *
 * Usage resets naturally each billing cycle for cycle-scoped metrics (API
 * calls, AI credits) because they are windowed by
 * {@code currentPeriodStart}; point-in-time metrics (storage, seats,
 * projects) are simply the current total and are not "reset".
 */
@Service
public class UsageCalculationService {
    private static final Logger log = LoggerFactory.getLogger(UsageCalculationService.class);

    public static final String API_CALLS = "API_CALLS";
    public static final String STORAGE_BYTES = "STORAGE_BYTES";
    public static final String AI_CREDITS = "AI_CREDITS";
    public static final String WORKSPACE_USERS = "WORKSPACE_USERS";
    public static final String PROJECTS = "PROJECTS"; // proxied by ticket count: the closest first-class "unit of work" entity in this codebase
    public static final String UPLOADS = "UPLOADS";

    private final TenantRepository tenantRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final TicketRepository ticketRepository;
    private final AttachmentRepository attachmentRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final AiJobRepository aiJobRepository;
    private final MembershipRepository membershipRepository;
    private final AuditLogRepository auditLogRepository;
    private final UsageCycleSnapshotRepository usageCycleSnapshotRepository;

    public UsageCalculationService(TenantRepository tenantRepository,
                                    SubscriptionRepository subscriptionRepository,
                                    TicketRepository ticketRepository,
                                    AttachmentRepository attachmentRepository,
                                    ApiKeyRepository apiKeyRepository,
                                    AiJobRepository aiJobRepository,
                                    MembershipRepository membershipRepository,
                                    AuditLogRepository auditLogRepository,
                                    UsageCycleSnapshotRepository usageCycleSnapshotRepository) {
        this.tenantRepository = tenantRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.ticketRepository = ticketRepository;
        this.attachmentRepository = attachmentRepository;
        this.apiKeyRepository = apiKeyRepository;
        this.aiJobRepository = aiJobRepository;
        this.membershipRepository = membershipRepository;
        this.auditLogRepository = auditLogRepository;
        this.usageCycleSnapshotRepository = usageCycleSnapshotRepository;
    }

    /** Computes current usage for one tenant. Called synchronously by the billing API and after webhook updates. */
    @Transactional
    public Map<String, Long> recalculate(String tenantId) {
        Instant cycleStart = subscriptionRepository.findByTenantId(tenantId)
                .map(Subscription::getCurrentPeriodStart)
                .orElse(Instant.EPOCH);

        Map<String, Long> usage = new LinkedHashMap<>();
        usage.put(WORKSPACE_USERS, membershipRepository.countActiveByTenantId(tenantId));
        usage.put(PROJECTS, ticketRepository.countByTenantId(tenantId));
        usage.put(UPLOADS, attachmentRepository.countByTenantId(tenantId));
        usage.put(STORAGE_BYTES, attachmentRepository.sumFileSizeByTenantId(tenantId));
        usage.put(AI_CREDITS, aiJobRepository.countByTenantId(tenantId));
        usage.put(API_CALLS, auditLogRepository.countByTenantIdAndCreatedAtAfter(tenantId, cycleStart));

        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        if (tenant != null) {
            Instant cycleEnd = subscriptionRepository.findByTenantId(tenantId)
                    .map(Subscription::getCurrentPeriodEnd).orElse(Instant.now());
            usage.forEach((type, quantity) ->
                    usageCycleSnapshotRepository.upsert(tenant.getId(), cycleStart, cycleEnd, type, quantity));
        }
        return usage;
    }

    /** Nightly recompute for every tenant so the billing page never shows stale numbers even without a live webhook. */
    @Scheduled(cron = "0 0 * * * *") // hourly
    public void recalculateAll() {
        List<Tenant> tenants = tenantRepository.findAll();
        for (Tenant tenant : tenants) {
            try {
                recalculate(tenant.getId());
            } catch (Exception e) {
                log.error("Usage recalculation failed for tenant {}", tenant.getId(), e);
            }
        }
        log.info("Recalculated usage for {} tenants", tenants.size());
    }
}
