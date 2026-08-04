package com.saas.platform.analytics;

import com.saas.platform.analytics.AnalyticsDtos.*;
import com.saas.platform.analytics.AnalyticsExportMapper.ExportTable;
import com.saas.platform.analytics.DashboardPreferenceDtos.DashboardLayoutResponse;
import com.saas.platform.analytics.DashboardPreferenceDtos.SaveLayoutRequest;
import com.saas.platform.audit.Audited;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.tenant.TenantContext;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/analytics")
@PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'AGENT')")
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final AnalyticsExportService exportService;
    private final AnalyticsRealtimeService realtimeService;
    private final DashboardPreferenceService dashboardPreferenceService;
    private final AnalyticsInsightsService insightsService;
    private final AnalyticsForecastService forecastService;

    public AnalyticsController(AnalyticsService analyticsService, AnalyticsExportService exportService,
                                AnalyticsRealtimeService realtimeService,
                                DashboardPreferenceService dashboardPreferenceService,
                                AnalyticsInsightsService insightsService,
                                AnalyticsForecastService forecastService) {
        this.analyticsService = analyticsService;
        this.exportService = exportService;
        this.realtimeService = realtimeService;
        this.dashboardPreferenceService = dashboardPreferenceService;
        this.insightsService = insightsService;
        this.forecastService = forecastService;
    }

    @GetMapping(value = "/stream", produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter stream(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return realtimeService.subscribe(tenantId(), resolve(range, from, to));
    }

    @GetMapping("/overview")
    public ResponseEntity<OverviewStats> overview(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getOverview(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/revenue")
    public ResponseEntity<RevenueResponse> revenue(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getRevenue(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/users")
    public ResponseEntity<UsersResponse> users(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getUsers(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/api-usage")
    public ResponseEntity<ApiUsageResponse> apiUsage(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getApiUsage(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/logins")
    public ResponseEntity<LoginsResponse> logins(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getLogins(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/tickets")
    public ResponseEntity<TicketsResponse> tickets(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getTickets(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/dashboard")
    public ResponseEntity<DashboardResponse> dashboard(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getDashboard(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/advanced")
    public ResponseEntity<AdvancedAnalyticsResponse> advanced(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getAdvancedAnalytics(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/insights")
    public ResponseEntity<com.saas.platform.analytics.AnalyticsInsightsDtos.InsightsResponse> insights(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(insightsService.generate(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/forecast")
    public ResponseEntity<com.saas.platform.analytics.AnalyticsForecastDtos.ForecastResponse> forecast(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "REVENUE") String metric,
            @RequestParam(defaultValue = "14") int horizonDays) {
        com.saas.platform.analytics.AnalyticsForecastDtos.ForecastMetric parsedMetric;
        try {
            parsedMetric = com.saas.platform.analytics.AnalyticsForecastDtos.ForecastMetric.valueOf(
                metric.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown forecast metric: " + metric);
        }
        return ResponseEntity.ok(forecastService.forecast(tenantId(), resolve(range, from, to), parsedMetric, horizonDays));
    }

    @GetMapping("/export")
    @Audited(action = "EXPORT_ANALYTICS_REPORT", category = "ANALYTICS", entityType = "AnalyticsReport")
    public ResponseEntity<byte[]> export(
            @RequestParam String report,
            @RequestParam(defaultValue = "csv") String format,
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        String reportKey = report.trim().toLowerCase(Locale.ROOT);
        AnalyticsExportService.Format exportFormat = parseFormat(format);
        AnalyticsDateRange dateRange = resolve(range, from, to);
        String tenantId = tenantId();

        List<ExportTable> tables = switch (reportKey) {
            case "overview" -> AnalyticsExportMapper.forOverview(analyticsService.getOverview(tenantId, dateRange));
            case "revenue" -> AnalyticsExportMapper.forRevenue(analyticsService.getRevenue(tenantId, dateRange));
            case "revenue-invoices" -> {
                LocalDate invoiceDay = date != null ? date : LocalDate.now();
                yield AnalyticsExportMapper.forInvoices(
                    analyticsService.getInvoices(tenantId, invoiceDay, 0, 1000, "created_at", "desc", null, null));
            }
            case "users" -> AnalyticsExportMapper.forUsers(analyticsService.getUsers(tenantId, dateRange));
            case "api-usage", "api_usage" -> AnalyticsExportMapper.forApiUsage(analyticsService.getApiUsage(tenantId, dateRange));
            case "logins" -> AnalyticsExportMapper.forLogins(analyticsService.getLogins(tenantId, dateRange));
            case "tickets" -> AnalyticsExportMapper.forTickets(analyticsService.getTickets(tenantId, dateRange));
            case "advanced" -> AnalyticsExportMapper.forAdvanced(analyticsService.getAdvancedAnalytics(tenantId, dateRange));
            case "dashboard" -> AnalyticsExportMapper.forDashboard(analyticsService.getDashboard(tenantId, dateRange));
            default -> throw new IllegalArgumentException("Unknown report: " + report);
        };

        byte[] body = exportService.export(reportKey, tables, exportFormat);
        String fileName = exportService.fileName(reportKey, exportFormat, LocalDate.now());

        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(exportService.contentType(exportFormat)))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName).build().toString())
            .body(body);
    }

    // ---- Drill-down: Revenue -> Day -> Transactions ------------------------

    @GetMapping("/drilldown/revenue/day")
    @Audited(action = "REVENUE_DAY_VIEWED", category = "ANALYTICS", entityType = "Revenue")
    public ResponseEntity<RevenueDayDetail> revenueDayDrilldown(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(analyticsService.getRevenueDayDetail(tenantId(), date));
    }

    @GetMapping("/drilldown/revenue/months")
    @Audited(action = "REVENUE_OVERVIEW_VIEWED", category = "ANALYTICS", entityType = "Revenue")
    public ResponseEntity<List<MonthlyRevenuePoint>> revenueByMonth(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getRevenueByMonth(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/drilldown/revenue/invoices")
    @Audited(action = "INVOICES_VIEWED", category = "ANALYTICS", entityType = "Invoice")
    public ResponseEntity<InvoicePage> invoicesDrilldown(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "created_at") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok(
            analyticsService.getInvoices(tenantId(), date, page, size, sortBy, sortDir, status, search));
    }

    @GetMapping("/drilldown/revenue/invoices/{invoiceId}")
    @Audited(action = "INVOICE_VIEWED", category = "ANALYTICS", entityType = "Invoice")
    public ResponseEntity<InvoiceDetail> invoiceDetailDrilldown(@PathVariable String invoiceId) {
        InvoiceDetail detail = analyticsService.getInvoiceDetail(tenantId(), invoiceId);
        if (detail == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(detail);
    }

    // ---- Drill-down: Users -> Day -> User -> Profile -----------------------

    @GetMapping("/drilldown/users/day")
    public ResponseEntity<List<ActiveUserRecord>> activeUsersDrilldown(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(analyticsService.getActiveUsersForDay(tenantId(), date));
    }

    @GetMapping("/drilldown/users/{userId}")
    public ResponseEntity<UserProfileDetail> userProfileDrilldown(
            @PathVariable String userId,
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        UserProfileDetail profile = analyticsService.getUserProfile(tenantId(), userId, resolve(range, from, to));
        if (profile == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(profile);
    }

    // ---- Drill-down: API Usage -> Endpoints -> Requests --------------------

    @GetMapping("/drilldown/api-usage/endpoints")
    public ResponseEntity<List<ApiEndpointSummary>> apiEndpointsDrilldown(
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(analyticsService.getApiEndpointSummaries(tenantId(), resolve(range, from, to)));
    }

    @GetMapping("/drilldown/api-usage/requests")
    public ResponseEntity<ApiRequestPage> apiRequestsDrilldown(
            @RequestParam String endpoint,
            @RequestParam String method,
            @RequestParam(defaultValue = "LAST_30_DAYS") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        return ResponseEntity.ok(analyticsService.getApiRequestsForEndpoint(
            tenantId(), endpoint, method, resolve(range, from, to), safePage, safeSize));
    }

    // ---- Dashboard customization: per-user widget layout --------------------

    @GetMapping("/dashboard-preferences")
    public ResponseEntity<DashboardLayoutResponse> getDashboardLayout(
            @AuthenticationPrincipal JwtAuthentication principal) {
        return ResponseEntity.ok(dashboardPreferenceService.getLayout(tenantId(), principal.userId()));
    }

    @PutMapping("/dashboard-preferences")
    @Audited(action = "DASHBOARD_LAYOUT_SAVE", category = "ANALYTICS")
    public ResponseEntity<DashboardLayoutResponse> saveDashboardLayout(
            @AuthenticationPrincipal JwtAuthentication principal,
            @RequestBody SaveLayoutRequest request) {
        return ResponseEntity.ok(
            dashboardPreferenceService.saveLayout(tenantId(), principal.userId(), request.layout()));
    }

    @DeleteMapping("/dashboard-preferences")
    @Audited(action = "DASHBOARD_LAYOUT_RESET", category = "ANALYTICS")
    public ResponseEntity<Void> resetDashboardLayout(@AuthenticationPrincipal JwtAuthentication principal) {
        dashboardPreferenceService.resetLayout(tenantId(), principal.userId());
        return ResponseEntity.noContent().build();
    }

    private AnalyticsExportService.Format parseFormat(String format) {
        return switch (format.trim().toLowerCase(Locale.ROOT)) {
            case "csv" -> AnalyticsExportService.Format.CSV;
            case "xlsx", "excel" -> AnalyticsExportService.Format.XLSX;
            case "pdf" -> AnalyticsExportService.Format.PDF;
            default -> throw new IllegalArgumentException("Unsupported export format: " + format);
        };
    }

    private String tenantId() {
        return TenantContext.getCurrentTenant();
    }

    private AnalyticsDateRange resolve(String range, LocalDate from, LocalDate to) {
        return AnalyticsDateRange.resolve(range, from, to);
    }
}
