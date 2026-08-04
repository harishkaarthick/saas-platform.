package com.saas.platform.analytics;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Resolves the {@code range} (+ optional {@code from}/{@code to}) query
 * parameters accepted by every analytics endpoint into a concrete
 * [start, end) instant window, plus the equal-length preceding window used
 * to compute growth percentages.
 */
public record AnalyticsDateRange(Instant start, Instant end, Instant previousStart, Instant previousEnd, int days) {

    public static AnalyticsDateRange resolve(String range, LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate rangeStart;
        LocalDate rangeEndInclusive;

        String normalized = range == null ? "LAST_30_DAYS" : range.trim().toUpperCase();

        switch (normalized) {
            case "TODAY" -> {
                rangeStart = today;
                rangeEndInclusive = today;
            }
            case "YESTERDAY" -> {
                rangeStart = today.minusDays(1);
                rangeEndInclusive = today.minusDays(1);
            }
            case "LAST_7_DAYS" -> {
                rangeStart = today.minusDays(6);
                rangeEndInclusive = today;
            }
            case "LAST_90_DAYS" -> {
                rangeStart = today.minusDays(89);
                rangeEndInclusive = today;
            }
            case "CUSTOM" -> {
                if (from == null || to == null) {
                    throw new IllegalArgumentException("from and to are required when range=CUSTOM");
                }
                if (from.isAfter(to)) {
                    throw new IllegalArgumentException("from must not be after to");
                }
                rangeStart = from;
                rangeEndInclusive = to;
            }
            case "LAST_30_DAYS" -> {
                rangeStart = today.minusDays(29);
                rangeEndInclusive = today;
            }
            default -> throw new IllegalArgumentException("Unsupported range: " + range);
        }

        Instant start = rangeStart.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant end = rangeEndInclusive.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        long spanDays = java.time.Duration.between(start, end).toDays();
        if (spanDays < 1) spanDays = 1;

        Instant previousEnd = start;
        Instant previousStart = start.minus(java.time.Duration.ofDays(spanDays));

        return new AnalyticsDateRange(start, end, previousStart, previousEnd, (int) spanDays);
    }
}
