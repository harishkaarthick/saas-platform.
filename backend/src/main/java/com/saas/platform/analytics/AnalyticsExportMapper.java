package com.saas.platform.analytics;

import com.saas.platform.analytics.AnalyticsDtos.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Converts each analytics report into one or more flat tables so the export
 * service only needs a single CSV/XLSX/PDF writer instead of one per report.
 */
public final class AnalyticsExportMapper {

    private AnalyticsExportMapper() {}

    public record ExportTable(String title, List<String> headers, List<List<String>> rows) {}

    public static List<ExportTable> forOverview(OverviewStats o) {
        List<List<String>> rows = List.of(
            List.of("Total Users", str(o.totalUsers())),
            List.of("Active Users", str(o.activeUsers())),
            List.of("New Users", str(o.newUsers())),
            List.of("Total Revenue", money(o.totalRevenue())),
            List.of("MRR", money(o.mrr())),
            List.of("ARR", money(o.arr())),
            List.of("API Requests", str(o.apiRequests())),
            List.of("Storage Used (bytes)", str(o.storageUsedBytes())),
            List.of("Active Sessions", str(o.activeSessions())),
            List.of("Tickets Created", str(o.ticketsCreated())),
            List.of("Tickets Closed", str(o.ticketsClosed())),
            List.of("Avg Response Time (min)", o.avgResponseTimeMinutes() == null ? "n/a" : String.format("%.1f", o.avgResponseTimeMinutes())),
            List.of("User Growth %", String.format("%.2f", o.userGrowthPct())),
            List.of("Revenue Growth %", String.format("%.2f", o.revenueGrowthPct())),
            List.of("API Request Growth %", String.format("%.2f", o.apiRequestGrowthPct())),
            List.of("Ticket Growth %", String.format("%.2f", o.ticketGrowthPct()))
        );
        return List.of(new ExportTable("Overview", List.of("Metric", "Value"), rows));
    }

    public static List<ExportTable> forInvoices(InvoicePage page) {
        List<List<String>> rows = page.invoices().stream()
            .map(inv -> List.of(
                inv.id(),
                inv.createdAt().toString(),
                inv.description() == null ? "" : inv.description(),
                inv.plan() == null ? "" : inv.plan(),
                inv.status(),
                inv.currency().toUpperCase() + " " + inv.amount()))
            .toList();
        return List.of(new ExportTable("Invoices",
            List.of("Invoice ID", "Date", "Description", "Plan", "Status", "Amount"), rows));
    }

    public static List<ExportTable> forRevenue(RevenueResponse r) {
        List<ExportTable> tables = new ArrayList<>();
        tables.add(new ExportTable("Summary", List.of("Metric", "Value"), List.of(
            List.of("Total Revenue", money(r.totalRevenue())),
            List.of("MRR", money(r.mrr())),
            List.of("ARR", money(r.arr()))
        )));
        List<List<String>> trendRows = r.trend().stream()
            .map(p -> List.of(p.date().toString(), money(p.value())))
            .toList();
        tables.add(new ExportTable("Daily Revenue", List.of("Date", "Revenue"), trendRows));
        return tables;
    }

    public static List<ExportTable> forUsers(UsersResponse u) {
        List<ExportTable> tables = new ArrayList<>();
        tables.add(new ExportTable("Summary", List.of("Metric", "Value"), List.of(
            List.of("Total Users", str(u.totalUsers())),
            List.of("New Users", str(u.newUsers())),
            List.of("Active Users", str(u.activeUsers()))
        )));
        tables.add(new ExportTable("User Growth", List.of("Date", "New Users", "Total Users"),
            u.userGrowth().stream().map(p -> List.of(p.date().toString(), str(p.newUsers()), str(p.totalUsers()))).toList()));
        tables.add(new ExportTable("Daily Active Users", List.of("Date", "Active Users"),
            u.dailyActiveUsers().stream().map(p -> List.of(p.date().toString(), str(p.value()))).toList()));
        tables.add(new ExportTable("Monthly Active Users", List.of("Month", "Active Users"),
            u.monthlyActiveUsers().stream().map(p -> List.of(p.month(), str(p.activeUsers()))).toList()));
        return tables;
    }

    public static List<ExportTable> forApiUsage(ApiUsageResponse a) {
        List<ExportTable> tables = new ArrayList<>();
        tables.add(new ExportTable("Summary", List.of("Metric", "Value"), List.of(
            List.of("Total Requests", str(a.totalRequests())),
            List.of("Avg Response Time (ms)", a.avgResponseTimeMs() == null ? "n/a" : String.format("%.1f", a.avgResponseTimeMs())),
            List.of("Error Rate %", String.format("%.2f", a.errorRatePct()))
        )));
        tables.add(new ExportTable("Usage Trend", List.of("Date", "Requests"),
            a.usageTrend().stream().map(p -> List.of(p.date().toString(), str(p.value()))).toList()));
        tables.add(new ExportTable("Top API Consumers", List.of("API Key", "Requests", "Avg Latency (ms)", "Errors"),
            a.topConsumers().stream().map(c -> List.of(
                c.apiKeyName(), str(c.requestCount()),
                c.avgResponseTimeMs() == null ? "n/a" : String.format("%.1f", c.avgResponseTimeMs()),
                str(c.errorCount()))).toList()));
        return tables;
    }

    public static List<ExportTable> forLogins(LoginsResponse l) {
        List<ExportTable> tables = new ArrayList<>();
        tables.add(new ExportTable("Summary", List.of("Metric", "Value"), List.of(
            List.of("Total Logins", str(l.totalLogins())),
            List.of("Active Sessions", str(l.activeSessions()))
        )));
        tables.add(new ExportTable("Login Activity", List.of("Date", "Logins"),
            l.loginActivity().stream().map(p -> List.of(p.date().toString(), str(p.value()))).toList()));
        tables.add(new ExportTable("Most Active Users", List.of("Email", "Role", "Logins", "Last Login"),
            l.mostActiveUsers().stream().map(u -> List.of(u.email(), u.role(), str(u.loginCount()), String.valueOf(u.lastLoginAt()))).toList()));
        return tables;
    }

    public static List<ExportTable> forTickets(TicketsResponse t) {
        List<ExportTable> tables = new ArrayList<>();
        tables.add(new ExportTable("Summary", List.of("Metric", "Value"), List.of(
            List.of("Tickets Created", str(t.ticketsCreated())),
            List.of("Tickets Closed", str(t.ticketsClosed())),
            List.of("Avg Response Time (min)", t.avgResponseTimeMinutes() == null ? "n/a" : String.format("%.1f", t.avgResponseTimeMinutes()))
        )));
        tables.add(new ExportTable("Resolution Trend", List.of("Date", "Avg Resolution (hrs)", "Resolved Count"),
            t.resolutionTrend().stream().map(p -> List.of(
                p.date().toString(),
                p.avgResolutionHours() == null ? "n/a" : String.format("%.1f", p.avgResolutionHours()),
                str(p.resolvedCount()))).toList()));
        return tables;
    }

    public static List<ExportTable> forDashboard(DashboardResponse d) {
        List<ExportTable> tables = new ArrayList<>(forOverview(d.overview()));
        tables.add(new ExportTable("Top Customers", List.of("Customer", "Email", "Tickets", "Open"),
            d.topCustomers().stream().map(c -> List.of(c.customerName(), c.customerEmail(), str(c.ticketCount()), str(c.openTickets()))).toList()));
        tables.add(new ExportTable("Top Organizations", List.of("Organization", "Tickets", "Resolved"),
            d.topOrganizations().stream().map(o -> List.of(o.organizationName(), str(o.ticketCount()), str(o.resolvedCount()))).toList()));
        tables.add(new ExportTable("Top API Consumers", List.of("API Key", "Requests", "Avg Latency (ms)", "Errors"),
            d.topApiConsumers().stream().map(c -> List.of(
                c.apiKeyName(), str(c.requestCount()),
                c.avgResponseTimeMs() == null ? "n/a" : String.format("%.1f", c.avgResponseTimeMs()),
                str(c.errorCount()))).toList()));
        tables.add(new ExportTable("Most Active Users", List.of("Email", "Role", "Logins", "Last Login"),
            d.mostActiveUsers().stream().map(u -> List.of(u.email(), u.role(), str(u.loginCount()), String.valueOf(u.lastLoginAt()))).toList()));
        return tables;
    }

    public static List<ExportTable> forAdvanced(AdvancedAnalyticsResponse a) {
        List<ExportTable> tables = new ArrayList<>();
        AdvancedMetrics m = a.metrics();
        tables.add(new ExportTable("Advanced Metrics", List.of("Metric", "Value"), List.of(
            List.of("Churn Rate %", String.format("%.2f", m.churnRatePct())),
            List.of("ARPU", money(m.arpu())),
            List.of("Customer Lifetime Value", money(m.customerLifetimeValue())),
            List.of("Net Revenue Retention %", String.format("%.2f", m.netRevenueRetentionPct())),
            List.of("Gross Revenue Retention %", String.format("%.2f", m.grossRevenueRetentionPct())),
            List.of("Avg API Response Time (ms)", m.avgApiResponseTimeMs() == null ? "n/a" : String.format("%.1f", m.avgApiResponseTimeMs())),
            List.of("Avg Session Duration (min)", m.avgSessionDurationMinutes() == null ? "n/a" : String.format("%.1f", m.avgSessionDurationMinutes())),
            List.of("Trial Conversion Rate %", String.format("%.2f", m.trialConversionRatePct()))
        )));
        tables.add(new ExportTable("Peak Usage Hours", List.of("Hour of Day", "Requests"),
            a.peakHours().stream().map(p -> List.of(str(p.hourOfDay()), str(p.requestCount()))).toList()));
        Benchmarks b = a.benchmarks();
        tables.add(new ExportTable("Benchmarks", List.of("Metric", "Value"), List.of(
            List.of("Best Revenue Day", b.bestRevenueDay() == null ? "n/a" : b.bestRevenueDay().toString() + " (" + money(b.bestRevenueAmount()) + ")"),
            List.of("Worst Revenue Day", b.worstRevenueDay() == null ? "n/a" : b.worstRevenueDay().toString() + " (" + money(b.worstRevenueAmount()) + ")"),
            List.of("Most Active Day", b.mostActiveDay() == null ? "n/a" : b.mostActiveDay().toString() + " (" + str(b.mostActiveDayLogins()) + " logins)")
        )));
        tables.add(new ExportTable("Top Browsers", List.of("Browser", "Sessions"),
            a.topBrowsers().stream().map(t -> List.of(t.browser(), str(t.sessionCount()))).toList()));
        tables.add(new ExportTable("Top Devices", List.of("Device", "Sessions"),
            a.topDevices().stream().map(t -> List.of(t.device(), str(t.sessionCount()))).toList()));
        return tables;
    }

    private static String str(long v) { return Long.toString(v); }

    private static String money(java.math.BigDecimal v) { return v == null ? "0.00" : v.toPlainString(); }
}