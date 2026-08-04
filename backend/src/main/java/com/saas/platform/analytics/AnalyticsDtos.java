package com.saas.platform.analytics;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Response records for the analytics module. Kept in one file, mirroring the
 * pattern used by AdminDashboardController's nested records, so DTO shape and
 * SQL projection stay easy to compare side by side.
 */
public class AnalyticsDtos {

    private AnalyticsDtos() {}

    // ---- Overview -------------------------------------------------------

    public record OverviewStats(
        long totalUsers,
        long activeUsers,
        long newUsers,
        BigDecimal totalRevenue,
        BigDecimal mrr,
        BigDecimal arr,
        long apiRequests,
        long storageUsedBytes,
        long activeSessions,
        long ticketsCreated,
        long ticketsClosed,
        Double avgResponseTimeMinutes,
        double userGrowthPct,
        double revenueGrowthPct,
        double apiRequestGrowthPct,
        double ticketGrowthPct
    ) {}

    // ---- Chart series points ---------------------------------------------

    public record DailyPoint(LocalDate date, long value) {}

    public record DailyValuePoint(LocalDate date, BigDecimal value) {}

    public record UserGrowthPoint(LocalDate date, long newUsers, long totalUsers) {}

    public record MonthlyActiveUsersPoint(String month, long activeUsers) {}

    public record SubscriptionGrowthPoint(LocalDate date, long newSubscriptions, long activeSubscriptions) {}

    public record TicketResolutionPoint(LocalDate date, Double avgResolutionHours, long resolvedCount) {}

    // ---- Tables -----------------------------------------------------------

    public record TopCustomer(String customerName, String customerEmail, long ticketCount, long openTickets) {}

    public record TopOrganization(String organizationName, long ticketCount, long resolvedCount) {}

    public record TopApiConsumer(String apiKeyId, String apiKeyName, long requestCount, Double avgResponseTimeMs, long errorCount) {}

    public record MostActiveUser(String userId, String email, String role, long loginCount, java.time.Instant lastLoginAt) {}

    // ---- Composite endpoint payloads --------------------------------------

    public record RevenueResponse(BigDecimal totalRevenue, BigDecimal mrr, BigDecimal arr, java.util.List<DailyValuePoint> trend) {}

    public record UsersResponse(long totalUsers, long newUsers, long activeUsers,
                                 java.util.List<UserGrowthPoint> userGrowth,
                                 java.util.List<DailyPoint> dailyActiveUsers,
                                 java.util.List<MonthlyActiveUsersPoint> monthlyActiveUsers) {}

    public record ApiUsageResponse(long totalRequests, Double avgResponseTimeMs, double errorRatePct,
                                    java.util.List<DailyPoint> usageTrend,
                                    java.util.List<TopApiConsumer> topConsumers) {}

    public record LoginsResponse(long totalLogins, long activeSessions,
                                  java.util.List<DailyPoint> loginActivity,
                                  java.util.List<MostActiveUser> mostActiveUsers) {}

    public record TicketsResponse(long ticketsCreated, long ticketsClosed, Double avgResponseTimeMinutes,
                                   java.util.List<DailyPoint> createdTrend,
                                   java.util.List<DailyPoint> closedTrend,
                                   java.util.List<TicketResolutionPoint> resolutionTrend) {}

    public record DashboardResponse(
        OverviewStats overview,
        java.util.List<UserGrowthPoint> userGrowth,
        java.util.List<DailyValuePoint> revenueTrend,
        java.util.List<DailyPoint> apiUsage,
        java.util.List<DailyPoint> dailyActiveUsers,
        java.util.List<MonthlyActiveUsersPoint> monthlyActiveUsers,
        java.util.List<SubscriptionGrowthPoint> subscriptionGrowth,
        java.util.List<DailyPoint> loginActivity,
        java.util.List<TicketResolutionPoint> ticketResolutionTime,
        java.util.List<TopCustomer> topCustomers,
        java.util.List<TopOrganization> topOrganizations,
        java.util.List<TopApiConsumer> topApiConsumers,
        java.util.List<MostActiveUser> mostActiveUsers
    ) {}

    // ---- Advanced / enterprise metrics -------------------------------------

    public record AdvancedMetrics(
        double churnRatePct,
        BigDecimal arpu,
        BigDecimal customerLifetimeValue,
        double netRevenueRetentionPct,
        double grossRevenueRetentionPct,
        Double avgApiResponseTimeMs,
        Double avgSessionDurationMinutes,
        double trialConversionRatePct
    ) {}

    public record BrowserUsage(String browser, long sessionCount) {}

    public record DeviceUsage(String device, long sessionCount) {}

    public record AdvancedAnalyticsResponse(
        AdvancedMetrics metrics,
        java.util.List<PeakHourPoint> peakHours,
        Benchmarks benchmarks,
        PeriodComparison comparison,
        java.util.List<BrowserUsage> topBrowsers,
        java.util.List<DeviceUsage> topDevices
    ) {}

    public record PeakHourPoint(int hourOfDay, long requestCount) {}

    public record Benchmarks(
        LocalDate bestRevenueDay,
        BigDecimal bestRevenueAmount,
        LocalDate worstRevenueDay,
        BigDecimal worstRevenueAmount,
        LocalDate mostActiveDay,
        long mostActiveDayLogins
    ) {}

    public record PeriodComparison(OverviewStats current, OverviewStats previous) {}

    // ---- Drill-down: Revenue -> Day -> Transactions -----------------------

    public record PaymentRecord(
        String id,
        BigDecimal amount,
        String currency,
        String status,
        String description,
        String plan,
        java.time.Instant createdAt
    ) {}

    public record SubscriptionSummary(
        String plan,
        String status,
        java.time.Instant currentPeriodStart,
        java.time.Instant currentPeriodEnd,
        java.time.Instant canceledAt
    ) {}

    public record RevenueDayDetail(
        LocalDate day,
        BigDecimal totalAmount,
        java.util.List<PaymentRecord> payments,
        SubscriptionSummary subscription
    ) {}

    // ---- Drill-down: Users -> Day -> User -> Profile ----------------------

    public record ActiveUserRecord(
        String userId,
        String email,
        String role,
        long loginCount,
        java.time.Instant lastLoginAt
    ) {}

    public record LoginRecord(java.time.Instant loginAt, String ipAddress, String userAgent, boolean success) {}

    public record UserProfileDetail(
        String userId,
        String email,
        String role,
        java.time.Instant joinedAt,
        long loginCountInRange,
        java.time.Instant lastLoginAt,
        long ticketsCreated,
        long ticketsOpen,
        java.util.List<LoginRecord> recentLogins
    ) {}

    // ---- Drill-down: API Usage -> Endpoints -> Requests -------------------

    public record ApiEndpointSummary(
        String endpoint,
        String httpMethod,
        long requestCount,
        Double avgResponseTimeMs,
        long errorCount,
        double errorRatePct
    ) {}

    public record ApiRequestRecord(
        String id,
        String endpoint,
        String httpMethod,
        int statusCode,
        int responseTimeMs,
        String userEmail,
        java.time.Instant createdAt
    ) {}

    public record ApiRequestPage(java.util.List<ApiRequestRecord> requests, long total, int page, int size) {}

    // ---- Drill-down: Revenue Overview -> Monthly -> Daily -> Invoices ------

    public record MonthlyRevenuePoint(String month, BigDecimal value) {}

    public record InvoicePage(java.util.List<PaymentRecord> invoices, long total, int page, int size) {}

    public record InvoiceDetail(PaymentRecord payment, SubscriptionSummary subscription) {}

    // ---- Real-time dashboard (SSE) -----------------------------------------

    public record RealtimeTick(java.time.Instant timestamp, OverviewStats overview) {}
}