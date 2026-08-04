package com.saas.platform.analytics;

import com.saas.platform.analytics.AnalyticsDtos.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class AnalyticsService {

    private static final int TABLE_LIMIT = 10;

    private final AnalyticsRepository repo;

    public AnalyticsService(AnalyticsRepository repo) {
        this.repo = repo;
    }

    public OverviewStats getOverview(String tenantId, AnalyticsDateRange range) {
        long totalUsers = repo.countTotalUsers(tenantId);
        long newUsers = repo.countNewUsers(tenantId, range.start(), range.end());
        long activeUsers = repo.countActiveUsers(tenantId, range.start(), range.end());
        BigDecimal revenue = repo.sumRevenue(tenantId, range.start(), range.end());
        BigDecimal mrr = repo.currentMrr(tenantId);
        BigDecimal arr = mrr.multiply(BigDecimal.valueOf(12));
        long apiRequests = repo.countApiRequests(tenantId, range.start(), range.end());
        long storageBytes = repo.storageUsedBytes(tenantId);
        long activeSessions = repo.countActiveSessions(tenantId);
        long ticketsCreated = repo.countTicketsCreated(tenantId, range.start(), range.end());
        long ticketsClosed = repo.countTicketsClosed(tenantId, range.start(), range.end());
        Double avgResponseMinutes = repo.avgFirstResponseMinutes(tenantId, range.start(), range.end());

        long prevNewUsers = repo.countNewUsers(tenantId, range.previousStart(), range.previousEnd());
        BigDecimal prevRevenue = repo.sumRevenue(tenantId, range.previousStart(), range.previousEnd());
        long prevApiRequests = repo.countApiRequests(tenantId, range.previousStart(), range.previousEnd());
        long prevTicketsCreated = repo.countTicketsCreated(tenantId, range.previousStart(), range.previousEnd());

        return new OverviewStats(
            totalUsers, activeUsers, newUsers, revenue, mrr, arr, apiRequests, storageBytes,
            activeSessions, ticketsCreated, ticketsClosed, avgResponseMinutes,
            growthPct(prevNewUsers, newUsers),
            growthPct(prevRevenue, revenue),
            growthPct(prevApiRequests, apiRequests),
            growthPct(prevTicketsCreated, ticketsCreated)
        );
    }

    public RevenueResponse getRevenue(String tenantId, AnalyticsDateRange range) {
        BigDecimal totalRevenue = repo.sumRevenue(tenantId, range.start(), range.end());
        BigDecimal mrr = repo.currentMrr(tenantId);
        BigDecimal arr = mrr.multiply(BigDecimal.valueOf(12));
        return new RevenueResponse(totalRevenue, mrr, arr, repo.revenueTrend(tenantId, range.start(), range.end()));
    }

    public UsersResponse getUsers(String tenantId, AnalyticsDateRange range) {
        return new UsersResponse(
            repo.countTotalUsers(tenantId),
            repo.countNewUsers(tenantId, range.start(), range.end()),
            repo.countActiveUsers(tenantId, range.start(), range.end()),
            repo.userGrowth(tenantId, range.start(), range.end()),
            repo.dailyActiveUsers(tenantId, range.start(), range.end()),
            repo.monthlyActiveUsers(tenantId, range.start(), range.end())
        );
    }

    public ApiUsageResponse getApiUsage(String tenantId, AnalyticsDateRange range) {
        return new ApiUsageResponse(
            repo.countApiRequests(tenantId, range.start(), range.end()),
            repo.avgApiResponseTimeMs(tenantId, range.start(), range.end()),
            repo.apiErrorRatePct(tenantId, range.start(), range.end()),
            repo.apiUsageTrend(tenantId, range.start(), range.end()),
            repo.topApiConsumers(tenantId, range.start(), range.end(), TABLE_LIMIT)
        );
    }

    public LoginsResponse getLogins(String tenantId, AnalyticsDateRange range) {
        return new LoginsResponse(
            repo.loginActivity(tenantId, range.start(), range.end()).stream().mapToLong(DailyPoint::value).sum(),
            repo.countActiveSessions(tenantId),
            repo.loginActivity(tenantId, range.start(), range.end()),
            repo.mostActiveUsers(tenantId, range.start(), range.end(), TABLE_LIMIT)
        );
    }

    public TicketsResponse getTickets(String tenantId, AnalyticsDateRange range) {
        return new TicketsResponse(
            repo.countTicketsCreated(tenantId, range.start(), range.end()),
            repo.countTicketsClosed(tenantId, range.start(), range.end()),
            repo.avgFirstResponseMinutes(tenantId, range.start(), range.end()),
            repo.dailyCountTicketsCreatedTrend(tenantId, range),
            repo.dailyCountTicketsClosedTrend(tenantId, range),
            repo.ticketResolutionTrend(tenantId, range.start(), range.end())
        );
    }

    public AdvancedMetrics getAdvancedMetrics(String tenantId, AnalyticsDateRange range) {
        double churn = repo.churnRatePct(tenantId, range.start(), range.end());
        BigDecimal arpu = repo.arpu(tenantId, range.start(), range.end());
        BigDecimal clv = repo.customerLifetimeValue(arpu, churn);
        double nrr = repo.netRevenueRetentionPct(tenantId, range.start(), range.end(), range.previousStart(), range.previousEnd());
        double grr = repo.grossRevenueRetentionPct(tenantId, range.start());
        Double avgApiMs = repo.avgApiResponseTimeMs(tenantId, range.start(), range.end());
        Double avgSessionMinutes = repo.avgSessionDurationMinutes(tenantId, range.start(), range.end());
        double trialConversion = repo.trialConversionRatePct(tenantId, range.start(), range.end());
        return new AdvancedMetrics(churn, arpu, clv, nrr, grr, avgApiMs, avgSessionMinutes, trialConversion);
    }

    public AdvancedAnalyticsResponse getAdvancedAnalytics(String tenantId, AnalyticsDateRange range) {
        return new AdvancedAnalyticsResponse(
            getAdvancedMetrics(tenantId, range),
            getPeakHours(tenantId, range),
            getBenchmarks(tenantId, range),
            getComparison(tenantId, range),
            repo.topBrowsers(tenantId, range.start(), range.end(), TABLE_LIMIT),
            repo.topDevices(tenantId, range.start(), range.end(), TABLE_LIMIT)
        );
    }

    public java.util.List<PeakHourPoint> getPeakHours(String tenantId, AnalyticsDateRange range) {
        return repo.peakUsageHours(tenantId, range.start(), range.end());
    }

    public Benchmarks getBenchmarks(String tenantId, AnalyticsDateRange range) {
        return repo.benchmarks(tenantId, range.start(), range.end());
    }

    public PeriodComparison getComparison(String tenantId, AnalyticsDateRange range) {
        OverviewStats current = getOverview(tenantId, range);
        AnalyticsDateRange previousRange = new AnalyticsDateRange(
            range.previousStart(), range.previousEnd(), range.previousStart(), range.previousEnd(), range.days());
        OverviewStats previous = getOverview(tenantId, previousRange);
        return new PeriodComparison(current, previous);
    }

    public DashboardResponse getDashboard(String tenantId, AnalyticsDateRange range) {
        return new DashboardResponse(
            getOverview(tenantId, range),
            repo.userGrowth(tenantId, range.start(), range.end()),
            repo.revenueTrend(tenantId, range.start(), range.end()),
            repo.apiUsageTrend(tenantId, range.start(), range.end()),
            repo.dailyActiveUsers(tenantId, range.start(), range.end()),
            repo.monthlyActiveUsers(tenantId, range.start(), range.end()),
            repo.subscriptionGrowth(tenantId, range.start(), range.end()),
            repo.loginActivity(tenantId, range.start(), range.end()),
            repo.ticketResolutionTrend(tenantId, range.start(), range.end()),
            repo.topCustomers(tenantId, range.start(), range.end(), TABLE_LIMIT),
            repo.topOrganizations(tenantId, range.start(), range.end(), TABLE_LIMIT),
            repo.topApiConsumers(tenantId, range.start(), range.end(), TABLE_LIMIT),
            repo.mostActiveUsers(tenantId, range.start(), range.end(), TABLE_LIMIT)
        );
    }

    // ---- Drill-down --------------------------------------------------------

    public RevenueDayDetail getRevenueDayDetail(String tenantId, java.time.LocalDate day) {
        java.util.List<PaymentRecord> payments = repo.paymentsForDay(tenantId, day);
        BigDecimal total = payments.stream()
            .filter(p -> "SUCCEEDED".equalsIgnoreCase(p.status()))
            .map(PaymentRecord::amount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        SubscriptionSummary subscription = repo.currentSubscription(tenantId);
        return new RevenueDayDetail(day, total, payments, subscription);
    }

    public java.util.List<MonthlyRevenuePoint> getRevenueByMonth(String tenantId, AnalyticsDateRange range) {
        return repo.revenueByMonth(tenantId, range.start(), range.end());
    }

    public InvoicePage getInvoices(String tenantId, java.time.LocalDate day, int page, int size,
                                    String sortBy, String sortDir, String status, String search) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        return repo.invoicesForDay(tenantId, day, safePage, safeSize, sortBy, sortDir, status, search);
    }

    public InvoiceDetail getInvoiceDetail(String tenantId, String invoiceId) {
        return repo.invoiceById(tenantId, invoiceId);
    }

    public java.util.List<ActiveUserRecord> getActiveUsersForDay(String tenantId, java.time.LocalDate day) {
        return repo.activeUsersForDay(tenantId, day);
    }

    public UserProfileDetail getUserProfile(String tenantId, String userId, AnalyticsDateRange range) {
        return repo.userProfile(tenantId, userId, range.start(), range.end());
    }

    public java.util.List<ApiEndpointSummary> getApiEndpointSummaries(String tenantId, AnalyticsDateRange range) {
        return repo.apiEndpointSummaries(tenantId, range.start(), range.end());
    }

    public ApiRequestPage getApiRequestsForEndpoint(String tenantId, String endpoint, String httpMethod,
                                                     AnalyticsDateRange range, int page, int size) {
        return repo.apiRequestsForEndpoint(tenantId, endpoint, httpMethod, range.start(), range.end(), page, size);
    }

    private double growthPct(long previous, long current) {
        if (previous == 0) return current == 0 ? 0.0 : 100.0;
        return BigDecimal.valueOf(current - previous)
            .divide(BigDecimal.valueOf(previous), 4, RoundingMode.HALF_UP)
            .multiply(BigDecimal.valueOf(100))
            .setScale(2, RoundingMode.HALF_UP)
            .doubleValue();
    }

    private double growthPct(BigDecimal previous, BigDecimal current) {
        if (previous == null) previous = BigDecimal.ZERO;
        if (current == null) current = BigDecimal.ZERO;
        if (previous.compareTo(BigDecimal.ZERO) == 0) {
            return current.compareTo(BigDecimal.ZERO) == 0 ? 0.0 : 100.0;
        }
        return current.subtract(previous)
            .divide(previous, 4, RoundingMode.HALF_UP)
            .multiply(BigDecimal.valueOf(100))
            .setScale(2, RoundingMode.HALF_UP)
            .doubleValue();
    }
}