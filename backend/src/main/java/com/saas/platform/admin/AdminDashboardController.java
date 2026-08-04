package com.saas.platform.admin;

import com.saas.platform.tenant.TenantContext;
import com.saas.platform.user.UserRole;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/dashboard")
@PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
public class AdminDashboardController {

    private final AdminDashboardRepository dashboardRepository;

    public AdminDashboardController(AdminDashboardRepository dashboardRepository) {
        this.dashboardRepository = dashboardRepository;
    }

    @GetMapping
    public ResponseEntity<DashboardSummary> getDashboard(
            @RequestParam(defaultValue = "30") int days) {
        String tenantId = TenantContext.getCurrentTenant();
        return ResponseEntity.ok(new DashboardSummary(
            dashboardRepository.getTicketStatusMetrics(tenantId),
            dashboardRepository.getAiUsageMetrics(tenantId, days),
            dashboardRepository.getSentimentDistribution(tenantId),
            dashboardRepository.getAgentLeaderboard(tenantId)
        ));
    }

    public record DashboardSummary(
        List<TicketStatusMetrics> ticketStatusMetrics,
        List<AiUsageMetrics> aiUsageMetrics,
        List<SentimentDistribution> sentimentDistribution,
        List<AgentLeaderboardEntry> agentLeaderboard
    ) {}

    public record TicketStatusMetrics(String status, Long count, Long last24h, java.math.BigDecimal avgHoursOpen) {}
    public record AiUsageMetrics(java.time.LocalDate day, String jobType, Long requestCount, Double avgTokens, java.math.BigDecimal totalCostCents, Long failureCount) {}
    public record SentimentDistribution(String sentiment, Long count, java.math.BigDecimal percentage) {}
    public record AgentLeaderboardEntry(String agentId, String agentEmail, Long ticketsHandled, Double avgFirstResponseMinutes, Double avgResponseIntervalMinutes, Long resolvedCount, java.math.BigDecimal resolutionRate) {}
}
