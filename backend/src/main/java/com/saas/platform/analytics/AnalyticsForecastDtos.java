package com.saas.platform.analytics;

import com.saas.platform.analytics.AnalyticsDtos.DailyValuePoint;

import java.time.LocalDate;
import java.util.List;

public class AnalyticsForecastDtos {

    private AnalyticsForecastDtos() {}

    public enum ForecastMetric { REVENUE, USERS, API_USAGE, SUBSCRIPTIONS, STORAGE }

    public record ForecastPoint(LocalDate date, double predicted, double lowerBound, double upperBound) {}

    public record ForecastResponse(
        ForecastMetric metric,
        List<DailyValuePoint> history,
        List<ForecastPoint> forecast,
        double trendPerDay,
        double confidenceLevelPct,
        boolean insufficientData
    ) {}
}
