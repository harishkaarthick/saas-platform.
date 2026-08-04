package com.saas.platform.analytics;

import java.time.Instant;
import java.util.List;

public class AnalyticsInsightsDtos {

    private AnalyticsInsightsDtos() {}

    public enum InsightType { POSITIVE, NEGATIVE, WARNING, RECOMMENDATION }

    public record Insight(InsightType type, String category, String title, String description) {}

    public record InsightsResponse(List<Insight> insights, Instant generatedAt) {}
}
