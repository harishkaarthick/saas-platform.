package com.saas.platform.analytics;

import com.saas.platform.analytics.AnalyticsDtos.DailyValuePoint;
import com.saas.platform.analytics.AnalyticsForecastDtos.ForecastMetric;
import com.saas.platform.analytics.AnalyticsForecastDtos.ForecastPoint;
import com.saas.platform.analytics.AnalyticsForecastDtos.ForecastResponse;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Forecasts Revenue, User Growth, API Usage, Subscriptions, and Storage a
 * configurable number of days ahead using ordinary least squares (linear
 * regression) over the real historical daily series for the selected date
 * range, with a 95% prediction interval computed from the regression's
 * residual error. This is the same method ("regression with confidence
 * bands") used by most lightweight forecasting dashboards; it is fully
 * explainable and requires no external ML service.
 */
@Service
public class AnalyticsForecastService {

    private static final int MIN_POINTS_FOR_REGRESSION = 5;

    private final AnalyticsRepository repo;

    public AnalyticsForecastService(AnalyticsRepository repo) {
        this.repo = repo;
    }

    public ForecastResponse forecast(String tenantId, AnalyticsDateRange range, ForecastMetric metric, int horizonDays) {
        int horizon = Math.min(Math.max(horizonDays, 1), 90);
        List<DailyValuePoint> history = loadSeries(tenantId, range, metric);

        if (history.size() < MIN_POINTS_FOR_REGRESSION) {
            return new ForecastResponse(metric, history, List.of(), 0.0, 95.0, true);
        }

        int n = history.size();
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            y[i] = history.get(i).value().doubleValue();
        }

        double xMean = (n - 1) / 2.0;
        double yMean = 0;
        for (double v : y) yMean += v;
        yMean /= n;

        double sumXY = 0;
        double sumXX = 0;
        for (int i = 0; i < n; i++) {
            double dx = i - xMean;
            sumXY += dx * (y[i] - yMean);
            sumXX += dx * dx;
        }
        double slope = sumXX == 0 ? 0 : sumXY / sumXX;
        double intercept = yMean - slope * xMean;

        double sumSquaredResiduals = 0;
        for (int i = 0; i < n; i++) {
            double predicted = intercept + slope * i;
            double residual = y[i] - predicted;
            sumSquaredResiduals += residual * residual;
        }
        double degreesOfFreedom = Math.max(n - 2, 1);
        double residualStdError = Math.sqrt(sumSquaredResiduals / degreesOfFreedom);
        // 95% prediction interval z-score approximation.
        double zScore = 1.96;

        LocalDate lastDate = history.get(n - 1).date();
        List<ForecastPoint> forecast = new ArrayList<>();
        for (int h = 1; h <= horizon; h++) {
            int xi = n - 1 + h;
            double predicted = intercept + slope * xi;
            double dx = xi - xMean;
            double se = residualStdError * Math.sqrt(1 + (1.0 / n) + (dx * dx) / (sumXX == 0 ? 1 : sumXX));
            double margin = zScore * se;
            double lower = Math.max(0, predicted - margin);
            double upper = Math.max(lower, predicted + margin);
            forecast.add(new ForecastPoint(lastDate.plusDays(h), round2(Math.max(0, predicted)), round2(lower), round2(upper)));
        }

        return new ForecastResponse(metric, history, forecast, round2(slope), 95.0, false);
    }

    private List<DailyValuePoint> loadSeries(String tenantId, AnalyticsDateRange range, ForecastMetric metric) {
        return switch (metric) {
            case REVENUE -> repo.revenueTrend(tenantId, range.start(), range.end());
            case USERS -> repo.userGrowth(tenantId, range.start(), range.end()).stream()
                .map(p -> new DailyValuePoint(p.date(), BigDecimal.valueOf(p.newUsers())))
                .toList();
            case API_USAGE -> repo.apiUsageTrend(tenantId, range.start(), range.end()).stream()
                .map(p -> new DailyValuePoint(p.date(), BigDecimal.valueOf(p.value())))
                .toList();
            case SUBSCRIPTIONS -> repo.subscriptionGrowth(tenantId, range.start(), range.end()).stream()
                .map(p -> new DailyValuePoint(p.date(), BigDecimal.valueOf(p.activeSubscriptions())))
                .toList();
            case STORAGE -> repo.storageTrend(tenantId, range.start(), range.end());
        };
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
