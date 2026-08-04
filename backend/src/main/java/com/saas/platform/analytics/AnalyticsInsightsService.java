package com.saas.platform.analytics;

import com.saas.platform.analytics.AnalyticsDtos.*;
import com.saas.platform.analytics.AnalyticsInsightsDtos.Insight;
import com.saas.platform.analytics.AnalyticsInsightsDtos.InsightType;
import com.saas.platform.analytics.AnalyticsInsightsDtos.InsightsResponse;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Generates plain-English "AI Insights" for the Analytics dashboard.
 *
 * These are computed with straightforward rules/thresholds over metrics the
 * Analytics module already calculates (growth rates, churn, retention, top
 * performers, peak hours, benchmarks) rather than a hosted LLM call — every
 * number quoted is real backend data for the tenant, and the output is
 * deterministic and explainable, which is what a growth/ops team actually
 * wants from a dashboard callout. If a hosted-LLM narrative layer is desired
 * later, it can sit on top of this by rephrasing these same facts.
 */
@Service
public class AnalyticsInsightsService {

    private static final double GROWTH_NOISE_FLOOR_PCT = 1.0;
    private static final double HIGH_CHURN_THRESHOLD_PCT = 5.0;
    private static final double HEALTHY_CHURN_THRESHOLD_PCT = 2.0;
    private static final double LOW_TRIAL_CONVERSION_PCT = 15.0;
    private static final double SLOW_API_RESPONSE_MS = 500.0;

    private final AnalyticsService analyticsService;

    public AnalyticsInsightsService(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    public InsightsResponse generate(String tenantId, AnalyticsDateRange range) {
        DashboardResponse dashboard = analyticsService.getDashboard(tenantId, range);
        AdvancedAnalyticsResponse advanced = analyticsService.getAdvancedAnalytics(tenantId, range);

        List<Insight> insights = new ArrayList<>();
        OverviewStats overview = dashboard.overview();

        addGrowthInsight(insights, "Revenue", overview.revenueGrowthPct(),
            "Revenue is up %s versus the previous period.",
            "Revenue is down %s versus the previous period.");
        addGrowthInsight(insights, "Users", overview.userGrowthPct(),
            "New user signups are up %s versus the previous period.",
            "New user signups are down %s versus the previous period.");
        addGrowthInsight(insights, "API usage", overview.apiRequestGrowthPct(),
            "API traffic is up %s versus the previous period — check capacity headroom.",
            "API traffic is down %s versus the previous period.");
        addGrowthInsight(insights, "Support volume", overview.ticketGrowthPct(),
            "New ticket volume is up %s versus the previous period.",
            "New ticket volume is down %s versus the previous period, easing support load.");

        addChurnInsight(insights, advanced.metrics().churnRatePct());
        addTrialConversionInsight(insights, advanced.metrics().trialConversionRatePct());
        addRetentionInsight(insights, "Net revenue retention", advanced.metrics().netRevenueRetentionPct());
        addRetentionInsight(insights, "Gross revenue retention", advanced.metrics().grossRevenueRetentionPct());
        addApiLatencyInsight(insights, advanced.metrics().avgApiResponseTimeMs());

        addTopPerformerInsights(insights, dashboard, advanced);
        addPeakHourInsight(insights, advanced);
        addBenchmarkInsights(insights, advanced.benchmarks());

        return new InsightsResponse(insights, Instant.now());
    }

    private void addGrowthInsight(List<Insight> out, String label, double pct, String upTemplate, String downTemplate) {
        if (Math.abs(pct) < GROWTH_NOISE_FLOOR_PCT) return;
        boolean up = pct > 0;
        String magnitude = formatPct(Math.abs(pct));
        out.add(new Insight(
            up ? InsightType.POSITIVE : InsightType.NEGATIVE,
            label,
            up ? label + " increased " + magnitude : label + " decreased " + magnitude,
            String.format(Locale.ROOT, up ? upTemplate : downTemplate, magnitude)
        ));
    }

    private void addChurnInsight(List<Insight> out, double churnRatePct) {
        if (churnRatePct >= HIGH_CHURN_THRESHOLD_PCT) {
            out.add(new Insight(InsightType.WARNING, "Churn",
                "Churn rate is elevated at " + formatPct(churnRatePct),
                "Customer churn is running above a healthy range. Consider reviewing at-risk accounts and recent cancellations."));
        } else if (churnRatePct <= HEALTHY_CHURN_THRESHOLD_PCT) {
            out.add(new Insight(InsightType.POSITIVE, "Churn",
                "Churn rate is healthy at " + formatPct(churnRatePct),
                "Customer churn remains low for the selected period."));
        }
    }

    private void addTrialConversionInsight(List<Insight> out, double trialConversionRatePct) {
        if (trialConversionRatePct <= 0) return;
        if (trialConversionRatePct < LOW_TRIAL_CONVERSION_PCT) {
            out.add(new Insight(InsightType.RECOMMENDATION, "Conversion",
                "Free trial conversion is " + formatPct(trialConversionRatePct),
                "Trial-to-paid conversion is on the lower side. Consider improving onboarding or adding a trial-ending nudge."));
        } else {
            out.add(new Insight(InsightType.POSITIVE, "Conversion",
                "Free trial conversion is " + formatPct(trialConversionRatePct),
                "Trial-to-paid conversion is performing well for the selected period."));
        }
    }

    private void addRetentionInsight(List<Insight> out, String label, double retentionPct) {
        if (retentionPct <= 0) return;
        if (retentionPct < 100) {
            out.add(new Insight(InsightType.NEGATIVE, "Retention",
                label + " is " + formatPct(retentionPct),
                label + " below 100% means churn and downgrades are outweighing expansion revenue from existing customers."));
        } else {
            out.add(new Insight(InsightType.POSITIVE, "Retention",
                label + " is " + formatPct(retentionPct),
                label + " above 100% means expansion revenue is outpacing churn and downgrades."));
        }
    }

    private void addApiLatencyInsight(List<Insight> out, Double avgApiResponseTimeMs) {
        if (avgApiResponseTimeMs == null) return;
        if (avgApiResponseTimeMs >= SLOW_API_RESPONSE_MS) {
            out.add(new Insight(InsightType.WARNING, "Performance",
                "Average API response time is " + Math.round(avgApiResponseTimeMs) + "ms",
                "API latency is elevated. Consider checking slow endpoints and recent deploys."));
        }
    }

    private void addTopPerformerInsights(List<Insight> out, DashboardResponse dashboard, AdvancedAnalyticsResponse advanced) {
        List<TopOrganization> topOrgs = dashboard.topOrganizations();
        if (topOrgs != null && !topOrgs.isEmpty()) {
            TopOrganization top = topOrgs.get(0);
            out.add(new Insight(InsightType.POSITIVE, "Organizations",
                top.organizationName() + " is the most active organization",
                top.organizationName() + " generated " + top.ticketCount() + " tickets in the selected period, the most of any organization."));
        }

        List<TopApiConsumer> topConsumers = dashboard.topApiConsumers();
        if (topConsumers != null && !topConsumers.isEmpty()) {
            TopApiConsumer top = topConsumers.get(0);
            out.add(new Insight(InsightType.POSITIVE, "API usage",
                (top.apiKeyName() != null ? top.apiKeyName() : "An API key") + " is the top API consumer",
                (top.apiKeyName() != null ? top.apiKeyName() : "This API key") + " made " + top.requestCount()
                    + " requests, the most of any consumer in the selected period."));
        }

        List<MostActiveUser> mostActive = dashboard.mostActiveUsers();
        if (mostActive != null && !mostActive.isEmpty()) {
            MostActiveUser top = mostActive.get(0);
            out.add(new Insight(InsightType.POSITIVE, "Users",
                top.email() + " is the most active user",
                top.email() + " logged in " + top.loginCount() + " times in the selected period."));
        }

        List<BrowserUsage> topBrowsers = advanced.topBrowsers();
        if (topBrowsers != null && !topBrowsers.isEmpty()) {
            BrowserUsage top = topBrowsers.get(0);
            out.add(new Insight(InsightType.RECOMMENDATION, "Usage",
                top.browser() + " is the most used browser",
                "Most sessions in the selected period came from " + top.browser()
                    + ". Prioritize QA and support for this browser."));
        }
    }

    private void addPeakHourInsight(List<Insight> out, AdvancedAnalyticsResponse advanced) {
        List<PeakHourPoint> peakHours = advanced.peakHours();
        if (peakHours == null || peakHours.isEmpty()) return;
        PeakHourPoint peak = peakHours.stream()
            .max((a, b) -> Long.compare(a.requestCount(), b.requestCount()))
            .orElse(null);
        if (peak == null || peak.requestCount() <= 0) return;
        out.add(new Insight(InsightType.RECOMMENDATION, "Capacity",
            String.format(Locale.ROOT, "Peak API usage is around %02d:00", peak.hourOfDay()),
            "Schedule maintenance windows and heavy jobs outside this hour to avoid contention with peak traffic."));
    }

    private void addBenchmarkInsights(List<Insight> out, Benchmarks benchmarks) {
        if (benchmarks == null) return;
        if (benchmarks.bestRevenueDay() != null) {
            out.add(new Insight(InsightType.POSITIVE, "Benchmarks",
                "Best revenue day was " + benchmarks.bestRevenueDay(),
                "Revenue peaked at " + benchmarks.bestRevenueAmount() + " on " + benchmarks.bestRevenueDay() + "."));
        }
        if (benchmarks.mostActiveDay() != null && benchmarks.mostActiveDayLogins() > 0) {
            out.add(new Insight(InsightType.POSITIVE, "Benchmarks",
                "Most active day was " + benchmarks.mostActiveDay(),
                benchmarks.mostActiveDay() + " had " + benchmarks.mostActiveDayLogins() + " logins, the most in the selected period."));
        }
    }

    private static String formatPct(double value) {
        return String.format(Locale.ROOT, "%.1f%%", value);
    }
}
