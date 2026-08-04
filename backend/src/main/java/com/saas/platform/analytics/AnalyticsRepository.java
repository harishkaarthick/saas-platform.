package com.saas.platform.analytics;

import com.saas.platform.analytics.AnalyticsDtos.*;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Repository
public class AnalyticsRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public AnalyticsRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private MapSqlParameterSource params(String tenantId, Instant start, Instant end) {
        return new MapSqlParameterSource()
            .addValue("tenantId", tenantId)
            .addValue("start", Timestamp.from(start))
            .addValue("end", Timestamp.from(end));
    }

    // ---- Simple scalar counters --------------------------------------------

    public long countTotalUsers(String tenantId) {
        Long v = jdbc.queryForObject(
            "SELECT COUNT(*) FROM users WHERE tenant_id = :tenantId",
            new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return v == null ? 0 : v;
    }

    public long countNewUsers(String tenantId, Instant start, Instant end) {
        Long v = jdbc.queryForObject(
            "SELECT COUNT(*) FROM users WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end",
            params(tenantId, start, end), Long.class);
        return v == null ? 0 : v;
    }

    public long countActiveUsers(String tenantId, Instant start, Instant end) {
        Long v = jdbc.queryForObject("""
            SELECT COUNT(DISTINCT user_id) FROM login_events
            WHERE tenant_id = :tenantId AND user_id IS NOT NULL
              AND success = TRUE AND created_at >= :start AND created_at < :end
            """, params(tenantId, start, end), Long.class);
        return v == null ? 0 : v;
    }

    public long countActiveSessions(String tenantId) {
        Long v = jdbc.queryForObject("""
            SELECT COUNT(*) FROM login_events
            WHERE tenant_id = :tenantId AND logged_out_at IS NULL
              AND created_at > NOW() - INTERVAL '24 hours'
            """, new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return v == null ? 0 : v;
    }

    public BigDecimal sumRevenue(String tenantId, Instant start, Instant end) {
        BigDecimal cents = jdbc.queryForObject("""
            SELECT COALESCE(SUM(amount_cents), 0) FROM payments
            WHERE tenant_id = :tenantId AND status = 'SUCCEEDED'
              AND created_at >= :start AND created_at < :end
            """, params(tenantId, start, end), BigDecimal.class);
        return toDollars(cents);
    }

    public BigDecimal currentMrr(String tenantId) {
        BigDecimal cents = jdbc.queryForObject("""
            SELECT COALESCE(SUM(pp.monthly_price_cents), 0)
            FROM subscriptions s
            JOIN plan_prices pp ON pp.plan = s.plan
            WHERE s.tenant_id = :tenantId AND UPPER(s.status) IN ('ACTIVE', 'TRIALING')
            """, new MapSqlParameterSource("tenantId", tenantId), BigDecimal.class);
        return toDollars(cents);
    }

    public long countApiRequests(String tenantId, Instant start, Instant end) {
        Long v = jdbc.queryForObject(
            "SELECT COUNT(*) FROM api_request_logs WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end",
            params(tenantId, start, end), Long.class);
        return v == null ? 0 : v;
    }

    public Double avgApiResponseTimeMs(String tenantId, Instant start, Instant end) {
        return jdbc.queryForObject(
            "SELECT AVG(response_time_ms) FROM api_request_logs WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end",
            params(tenantId, start, end), Double.class);
    }

    public double apiErrorRatePct(String tenantId, Instant start, Instant end) {
        Double v = jdbc.queryForObject("""
            SELECT COALESCE(ROUND(COUNT(*) FILTER (WHERE status_code >= 400) * 100.0 / NULLIF(COUNT(*), 0), 2), 0)
            FROM api_request_logs WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end
            """, params(tenantId, start, end), Double.class);
        return v == null ? 0 : v;
    }

    public long storageUsedBytes(String tenantId) {
        Long v = jdbc.queryForObject(
            "SELECT COALESCE(SUM(file_size), 0) FROM attachments WHERE tenant_id = :tenantId",
            new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return v == null ? 0 : v;
    }

    // Daily storage snapshot as-of each day, based on the most recent snapshot
    // recorded before the next day boundary. Backs the Storage Forecast.
    public List<DailyValuePoint> storageTrend(String tenantId, Instant start, Instant end) {
        String sql = """
            SELECT d::date AS day,
                   COALESCE((
                       SELECT s.bytes_used FROM storage_snapshots s
                       WHERE s.tenant_id = :tenantId AND s.recorded_at < d + INTERVAL '1 day'
                       ORDER BY s.recorded_at DESC LIMIT 1
                   ), 0) AS bytes_used
            FROM generate_series(:start::date, (:end::date - INTERVAL '1 day'), INTERVAL '1 day') d
            ORDER BY d
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) ->
            new DailyValuePoint(rs.getObject("day", LocalDate.class), BigDecimal.valueOf(rs.getLong("bytes_used"))));
    }

    public long countTicketsCreated(String tenantId, Instant start, Instant end) {
        Long v = jdbc.queryForObject(
            "SELECT COUNT(*) FROM tickets WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end AND deleted_at IS NULL",
            params(tenantId, start, end), Long.class);
        return v == null ? 0 : v;
    }

    public long countTicketsClosed(String tenantId, Instant start, Instant end) {
        Long v = jdbc.queryForObject("""
            SELECT COUNT(*) FROM tickets
            WHERE tenant_id = :tenantId AND resolved_at IS NOT NULL
              AND resolved_at >= :start AND resolved_at < :end AND deleted_at IS NULL
            """, params(tenantId, start, end), Long.class);
        return v == null ? 0 : v;
    }

    public Double avgFirstResponseMinutes(String tenantId, Instant start, Instant end) {
        return jdbc.queryForObject("""
            WITH first_responses AS (
                SELECT DISTINCT ON (tm.ticket_id) tm.ticket_id, tm.created_at
                FROM ticket_messages tm
                WHERE tm.tenant_id = :tenantId AND tm.sender_type <> 'CUSTOMER'
                ORDER BY tm.ticket_id, tm.created_at ASC
            )
            SELECT AVG(EXTRACT(EPOCH FROM (fr.created_at - t.created_at)) / 60.0)
            FROM tickets t
            JOIN first_responses fr ON fr.ticket_id = t.id
            WHERE t.tenant_id = :tenantId AND t.created_at >= :start AND t.created_at < :end
            """, params(tenantId, start, end), Double.class);
    }

    // ---- Chart series -------------------------------------------------------

    public List<UserGrowthPoint> userGrowth(String tenantId, Instant start, Instant end) {
        long baseline = jdbc.queryForObject(
            "SELECT COUNT(*) FROM users WHERE tenant_id = :tenantId AND created_at < :start",
            params(tenantId, start, end), Long.class);

        List<DailyPoint> newUsersPerDay = dailyCount(
            "SELECT created_at AS ts FROM users WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end",
            tenantId, start, end);

        java.util.List<UserGrowthPoint> result = new java.util.ArrayList<>();
        long running = baseline;
        for (DailyPoint p : newUsersPerDay) {
            running += p.value();
            result.add(new UserGrowthPoint(p.date(), p.value(), running));
        }
        return result;
    }

    public List<DailyValuePoint> revenueTrend(String tenantId, Instant start, Instant end) {
        String sql = """
            SELECT d::date AS day, COALESCE(SUM(p.amount_cents), 0) AS cents
            FROM generate_series(:start::date, (:end::date - INTERVAL '1 day'), INTERVAL '1 day') d
            LEFT JOIN payments p ON p.tenant_id = :tenantId AND p.status = 'SUCCEEDED'
                AND p.created_at >= d AND p.created_at < d + INTERVAL '1 day'
            GROUP BY d
            ORDER BY d
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) ->
            new DailyValuePoint(rs.getObject("day", LocalDate.class), toDollars(rs.getBigDecimal("cents"))));
    }

    public List<DailyPoint> apiUsageTrend(String tenantId, Instant start, Instant end) {
        return dailyCount(
            "SELECT created_at AS ts FROM api_request_logs WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end",
            tenantId, start, end);
    }

    public List<DailyPoint> dailyActiveUsers(String tenantId, Instant start, Instant end) {
        String sql = """
            SELECT d::date AS day, COUNT(DISTINCT le.user_id) AS cnt
            FROM generate_series(:start::date, (:end::date - INTERVAL '1 day'), INTERVAL '1 day') d
            LEFT JOIN login_events le ON le.tenant_id = :tenantId AND le.success = TRUE AND le.user_id IS NOT NULL
                AND le.created_at >= d AND le.created_at < d + INTERVAL '1 day'
            GROUP BY d
            ORDER BY d
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) ->
            new DailyPoint(rs.getObject("day", LocalDate.class), rs.getLong("cnt")));
    }

    public List<MonthlyActiveUsersPoint> monthlyActiveUsers(String tenantId, Instant start, Instant end) {
        String sql = """
            SELECT TO_CHAR(month, 'YYYY-MM') AS month_label, COUNT(DISTINCT le.user_id) AS cnt
            FROM generate_series(date_trunc('month', :start::date), date_trunc('month', (:end::date - INTERVAL '1 day')), INTERVAL '1 month') month
            LEFT JOIN login_events le ON le.tenant_id = :tenantId AND le.success = TRUE AND le.user_id IS NOT NULL
                AND le.created_at >= month AND le.created_at < month + INTERVAL '1 month'
            GROUP BY month
            ORDER BY month
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) ->
            new MonthlyActiveUsersPoint(rs.getString("month_label"), rs.getLong("cnt")));
    }

    public List<SubscriptionGrowthPoint> subscriptionGrowth(String tenantId, Instant start, Instant end) {
        long baseline = jdbc.queryForObject("""
            SELECT COUNT(*) FROM subscriptions
            WHERE tenant_id = :tenantId AND created_at < :start AND UPPER(status) IN ('ACTIVE', 'TRIALING')
            """, params(tenantId, start, end), Long.class);

        String sql = """
            SELECT d::date AS day, COUNT(s.id) AS new_subs
            FROM generate_series(:start::date, (:end::date - INTERVAL '1 day'), INTERVAL '1 day') d
            LEFT JOIN subscriptions s ON s.tenant_id = :tenantId
                AND s.created_at >= d AND s.created_at < d + INTERVAL '1 day'
            GROUP BY d
            ORDER BY d
            """;
        List<DailyPoint> perDay = jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) ->
            new DailyPoint(rs.getObject("day", LocalDate.class), rs.getLong("new_subs")));

        java.util.List<SubscriptionGrowthPoint> result = new java.util.ArrayList<>();
        long running = baseline;
        for (DailyPoint p : perDay) {
            running += p.value();
            result.add(new SubscriptionGrowthPoint(p.date(), p.value(), running));
        }
        return result;
    }

    public List<DailyPoint> loginActivity(String tenantId, Instant start, Instant end) {
        return dailyCount(
            "SELECT created_at AS ts FROM login_events WHERE tenant_id = :tenantId AND success = TRUE AND created_at >= :start AND created_at < :end",
            tenantId, start, end);
    }

    public List<DailyPoint> dailyCountTicketsCreatedTrend(String tenantId, AnalyticsDateRange range) {
        return dailyCount(
            "SELECT created_at AS ts FROM tickets WHERE tenant_id = :tenantId AND deleted_at IS NULL AND created_at >= :start AND created_at < :end",
            tenantId, range.start(), range.end());
    }

    public List<DailyPoint> dailyCountTicketsClosedTrend(String tenantId, AnalyticsDateRange range) {
        return dailyCount(
            "SELECT resolved_at AS ts FROM tickets WHERE tenant_id = :tenantId AND deleted_at IS NULL AND resolved_at IS NOT NULL AND resolved_at >= :start AND resolved_at < :end",
            tenantId, range.start(), range.end());
    }

    public List<TicketResolutionPoint> ticketResolutionTrend(String tenantId, Instant start, Instant end) {
        String sql = """
            SELECT d::date AS day,
                   AVG(EXTRACT(EPOCH FROM (t.resolved_at - t.created_at)) / 3600.0) AS avg_hours,
                   COUNT(t.id) AS resolved_count
            FROM generate_series(:start::date, (:end::date - INTERVAL '1 day'), INTERVAL '1 day') d
            LEFT JOIN tickets t ON t.tenant_id = :tenantId AND t.resolved_at IS NOT NULL
                AND t.resolved_at >= d AND t.resolved_at < d + INTERVAL '1 day'
            GROUP BY d
            ORDER BY d
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) -> {
            Double avgHours = rs.getObject("avg_hours") == null ? null : rs.getDouble("avg_hours");
            return new TicketResolutionPoint(rs.getObject("day", LocalDate.class), avgHours, rs.getLong("resolved_count"));
        });
    }

    // ---- Tables ---------------------------------------------------------

    public List<TopCustomer> topCustomers(String tenantId, Instant start, Instant end, int limit) {
        String sql = """
            SELECT COALESCE(customer_name, 'Unknown') AS customer_name,
                   COALESCE(customer_email, 'unknown') AS customer_email,
                   COUNT(*) AS ticket_count,
                   COUNT(*) FILTER (WHERE status NOT IN ('RESOLVED', 'CLOSED')) AS open_tickets
            FROM tickets
            WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end
              AND deleted_at IS NULL AND customer_email IS NOT NULL
            GROUP BY customer_name, customer_email
            ORDER BY ticket_count DESC
            LIMIT :limit
            """;
        MapSqlParameterSource p = params(tenantId, start, end).addValue("limit", limit);
        return jdbc.query(sql, p, (rs, rowNum) -> new TopCustomer(
            rs.getString("customer_name"), rs.getString("customer_email"),
            rs.getLong("ticket_count"), rs.getLong("open_tickets")));
    }

    public List<TopOrganization> topOrganizations(String tenantId, Instant start, Instant end, int limit) {
        String sql = """
            SELECT COALESCE(organization_name, 'Unknown') AS organization_name,
                   COUNT(*) AS ticket_count,
                   COUNT(*) FILTER (WHERE status IN ('RESOLVED', 'CLOSED')) AS resolved_count
            FROM tickets
            WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end
              AND deleted_at IS NULL AND organization_name IS NOT NULL
            GROUP BY organization_name
            ORDER BY ticket_count DESC
            LIMIT :limit
            """;
        MapSqlParameterSource p = params(tenantId, start, end).addValue("limit", limit);
        return jdbc.query(sql, p, (rs, rowNum) -> new TopOrganization(
            rs.getString("organization_name"), rs.getLong("ticket_count"), rs.getLong("resolved_count")));
    }

    public List<TopApiConsumer> topApiConsumers(String tenantId, Instant start, Instant end, int limit) {
        String sql = """
            SELECT COALESCE(ak.id::text, 'unassigned') AS api_key_id,
                   COALESCE(ak.name, 'Unassigned key') AS api_key_name,
                   COUNT(*) AS request_count,
                   AVG(l.response_time_ms) AS avg_response_time_ms,
                   COUNT(*) FILTER (WHERE l.status_code >= 400) AS error_count
            FROM api_request_logs l
            LEFT JOIN api_keys ak ON ak.id = l.api_key_id
            WHERE l.tenant_id = :tenantId AND l.created_at >= :start AND l.created_at < :end
            GROUP BY ak.id, ak.name
            ORDER BY request_count DESC
            LIMIT :limit
            """;
        MapSqlParameterSource p = params(tenantId, start, end).addValue("limit", limit);
        return jdbc.query(sql, p, (rs, rowNum) -> new TopApiConsumer(
            rs.getString("api_key_id"), rs.getString("api_key_name"), rs.getLong("request_count"),
            rs.getObject("avg_response_time_ms") == null ? null : rs.getDouble("avg_response_time_ms"),
            rs.getLong("error_count")));
    }

    public List<MostActiveUser> mostActiveUsers(String tenantId, Instant start, Instant end, int limit) {
        String sql = """
            SELECT u.id AS user_id, u.email AS email, u.role AS role,
                   COUNT(le.id) AS login_count, MAX(le.created_at) AS last_login_at
            FROM login_events le
            JOIN users u ON u.id = le.user_id
            WHERE le.tenant_id = :tenantId AND le.success = TRUE
              AND le.created_at >= :start AND le.created_at < :end
            GROUP BY u.id, u.email, u.role
            ORDER BY login_count DESC
            LIMIT :limit
            """;
        MapSqlParameterSource p = params(tenantId, start, end).addValue("limit", limit);
        return jdbc.query(sql, p, (rs, rowNum) -> new MostActiveUser(
            rs.getString("user_id"), rs.getString("email"), rs.getString("role"),
            rs.getLong("login_count"), rs.getTimestamp("last_login_at").toInstant()));
    }

    // ---- Advanced / enterprise metrics -------------------------------------

    /** Subscriptions active at the start of the window that canceled during it, as a % of that starting base. */
    public double churnRatePct(String tenantId, Instant start, Instant end) {
        Long baseCount = jdbc.queryForObject("""
            SELECT COUNT(*) FROM subscriptions
            WHERE tenant_id = :tenantId AND created_at < :start
              AND (canceled_at IS NULL OR canceled_at >= :start)
            """, params(tenantId, start, end), Long.class);
        if (baseCount == null || baseCount == 0) return 0.0;
        Long churned = jdbc.queryForObject("""
            SELECT COUNT(*) FROM subscriptions
            WHERE tenant_id = :tenantId AND created_at < :start
              AND canceled_at IS NOT NULL AND canceled_at >= :start AND canceled_at < :end
            """, params(tenantId, start, end), Long.class);
        return round2(100.0 * (churned == null ? 0 : churned) / baseCount);
    }

    public BigDecimal arpu(String tenantId, Instant start, Instant end) {
        BigDecimal revenue = sumRevenue(tenantId, start, end);
        long activeUsers = countActiveUsers(tenantId, start, end);
        if (activeUsers == 0) return BigDecimal.ZERO;
        return revenue.divide(BigDecimal.valueOf(activeUsers), 2, java.math.RoundingMode.HALF_UP);
    }

    /** Simple CLV approximation: ARPU / churn rate (as a fraction), capped when churn is ~0 to avoid a divide-by-zero blowup. */
    public BigDecimal customerLifetimeValue(BigDecimal arpu, double churnRatePct) {
        double churnFraction = Math.max(churnRatePct / 100.0, 0.02);
        return arpu.divide(BigDecimal.valueOf(churnFraction), 2, java.math.RoundingMode.HALF_UP);
    }

    /** Net revenue retention: revenue this period vs the same-length prior period. Expansion can push this above 100%. */
    public double netRevenueRetentionPct(String tenantId, Instant start, Instant end, Instant previousStart, Instant previousEnd) {
        BigDecimal previous = sumRevenue(tenantId, previousStart, previousEnd);
        BigDecimal current = sumRevenue(tenantId, start, end);
        if (previous.compareTo(BigDecimal.ZERO) == 0) {
            // No baseline revenue to retain: only meaningful reading is "fully retained" when there's
            // also nothing new, otherwise NRR isn't a well-defined ratio (would be an infinite expansion).
            return current.compareTo(BigDecimal.ZERO) == 0 ? 100.0 : 0.0;
        }
        return round2(current.divide(previous, 4, java.math.RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)).doubleValue());
    }

    /**
     * Gross revenue retention: starting MRR minus MRR lost to cancellations during the window, as a % of
     * starting MRR. Unlike NRR this is capped at 100% and ignores expansion revenue, since GRR is meant to
     * isolate retention/churn from upsell. Downgrades aren't included because the schema doesn't retain a
     * plan-change history for currently-active subscriptions (only cancellation is tracked).
     */
    public double grossRevenueRetentionPct(String tenantId, Instant start) {
        BigDecimal startingMrr = jdbc.queryForObject("""
            SELECT COALESCE(SUM(pp.monthly_price_cents), 0) FROM subscriptions s
            JOIN plan_prices pp ON pp.plan = s.plan
            WHERE s.tenant_id = :tenantId AND s.created_at < :start
              AND (s.canceled_at IS NULL OR s.canceled_at >= :start)
            """, new MapSqlParameterSource("tenantId", tenantId).addValue("start", Timestamp.from(start)), BigDecimal.class);
        if (startingMrr == null || startingMrr.compareTo(BigDecimal.ZERO) == 0) return 100.0;

        BigDecimal churnedMrr = jdbc.queryForObject("""
            SELECT COALESCE(SUM(pp.monthly_price_cents), 0) FROM subscriptions s
            JOIN plan_prices pp ON pp.plan = s.plan
            WHERE s.tenant_id = :tenantId AND s.created_at < :start
              AND s.canceled_at IS NOT NULL AND s.canceled_at >= :start
            """, new MapSqlParameterSource("tenantId", tenantId).addValue("start", Timestamp.from(start)), BigDecimal.class);
        if (churnedMrr == null) churnedMrr = BigDecimal.ZERO;

        double pct = startingMrr.subtract(churnedMrr)
            .divide(startingMrr, 4, java.math.RoundingMode.HALF_UP)
            .multiply(BigDecimal.valueOf(100))
            .doubleValue();
        return round2(Math.max(0.0, Math.min(100.0, pct)));
    }

    /** Average logged-in session length for sessions that have ended within the window. */
    public Double avgSessionDurationMinutes(String tenantId, Instant start, Instant end) {
        return jdbc.queryForObject("""
            SELECT AVG(EXTRACT(EPOCH FROM (logged_out_at - created_at)) / 60.0)
            FROM login_events
            WHERE tenant_id = :tenantId AND success = TRUE
              AND logged_out_at IS NOT NULL
              AND created_at >= :start AND created_at < :end
            """, params(tenantId, start, end), Double.class);
    }

    /**
     * Approximate trial-to-paid conversion: of subscriptions created in the window, the share that are
     * currently ACTIVE rather than still TRIALING or CANCELED. This is a proxy, not a true cohort
     * conversion rate, because the schema tracks only the current subscription status rather than a
     * status-change history (so "started trialing, later converted" can't be distinguished from
     * "started active directly"). Flagged clearly rather than presented as an exact figure.
     */
    public double trialConversionRatePct(String tenantId, Instant start, Instant end) {
        Long createdCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM subscriptions WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end",
            params(tenantId, start, end), Long.class);
        if (createdCount == null || createdCount == 0) return 0.0;
        Long activeCount = jdbc.queryForObject("""
            SELECT COUNT(*) FROM subscriptions
            WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end
              AND UPPER(status) = 'ACTIVE'
            """, params(tenantId, start, end), Long.class);
        return round2(100.0 * (activeCount == null ? 0 : activeCount) / createdCount);
    }

    public List<BrowserUsage> topBrowsers(String tenantId, Instant start, Instant end, int limit) {
        String sql = """
            SELECT browser, COUNT(*) AS cnt FROM (
                SELECT CASE
                    WHEN user_agent ILIKE '%Edg/%' THEN 'Edge'
                    WHEN user_agent ILIKE '%OPR/%' OR user_agent ILIKE '%Opera%' THEN 'Opera'
                    WHEN user_agent ILIKE '%Firefox/%' THEN 'Firefox'
                    WHEN user_agent ILIKE '%Chrome/%' THEN 'Chrome'
                    WHEN user_agent ILIKE '%Safari/%' THEN 'Safari'
                    ELSE 'Other'
                END AS browser
                FROM login_events
                WHERE tenant_id = :tenantId AND success = TRUE
                  AND created_at >= :start AND created_at < :end
                  AND user_agent IS NOT NULL
            ) t
            GROUP BY browser
            ORDER BY cnt DESC
            LIMIT :limit
            """;
        MapSqlParameterSource p = params(tenantId, start, end).addValue("limit", limit);
        return jdbc.query(sql, p, (rs, rowNum) -> new BrowserUsage(rs.getString("browser"), rs.getLong("cnt")));
    }

    public List<DeviceUsage> topDevices(String tenantId, Instant start, Instant end, int limit) {
        String sql = """
            SELECT device, COUNT(*) AS cnt FROM (
                SELECT CASE
                    WHEN user_agent ILIKE '%iPad%' OR user_agent ILIKE '%Tablet%' THEN 'Tablet'
                    WHEN user_agent ILIKE '%Mobile%' OR user_agent ILIKE '%iPhone%' OR user_agent ILIKE '%Android%' THEN 'Mobile'
                    ELSE 'Desktop'
                END AS device
                FROM login_events
                WHERE tenant_id = :tenantId AND success = TRUE
                  AND created_at >= :start AND created_at < :end
                  AND user_agent IS NOT NULL
            ) t
            GROUP BY device
            ORDER BY cnt DESC
            LIMIT :limit
            """;
        MapSqlParameterSource p = params(tenantId, start, end).addValue("limit", limit);
        return jdbc.query(sql, p, (rs, rowNum) -> new DeviceUsage(rs.getString("device"), rs.getLong("cnt")));
    }

    public List<PeakHourPoint> peakUsageHours(String tenantId, Instant start, Instant end) {
        String sql = """
            SELECT EXTRACT(HOUR FROM created_at)::int AS hr, COUNT(*) AS cnt
            FROM api_request_logs
            WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end
            GROUP BY hr
            ORDER BY hr
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) ->
            new PeakHourPoint(rs.getInt("hr"), rs.getLong("cnt")));
    }

    public Benchmarks benchmarks(String tenantId, Instant start, Instant end) {
        var best = jdbc.query("""
            SELECT day, cents FROM (
                SELECT d::date AS day, COALESCE(SUM(p.amount_cents), 0) AS cents
                FROM generate_series(:start::date, (:end::date - INTERVAL '1 day'), INTERVAL '1 day') d
                LEFT JOIN payments p ON p.tenant_id = :tenantId AND p.status = 'SUCCEEDED'
                    AND p.created_at >= d AND p.created_at < d + INTERVAL '1 day'
                GROUP BY d
            ) days
            ORDER BY cents DESC LIMIT 1
            """, params(tenantId, start, end), (rs, rowNum) ->
            new Object[]{rs.getObject("day", LocalDate.class), toDollars(rs.getBigDecimal("cents"))});

        var worst = jdbc.query("""
            SELECT day, cents FROM (
                SELECT d::date AS day, COALESCE(SUM(p.amount_cents), 0) AS cents
                FROM generate_series(:start::date, (:end::date - INTERVAL '1 day'), INTERVAL '1 day') d
                LEFT JOIN payments p ON p.tenant_id = :tenantId AND p.status = 'SUCCEEDED'
                    AND p.created_at >= d AND p.created_at < d + INTERVAL '1 day'
                GROUP BY d
            ) days
            ORDER BY cents ASC LIMIT 1
            """, params(tenantId, start, end), (rs, rowNum) ->
            new Object[]{rs.getObject("day", LocalDate.class), toDollars(rs.getBigDecimal("cents"))});

        var mostActive = jdbc.query("""
            SELECT day, cnt FROM (
                SELECT d::date AS day, COUNT(le.id) AS cnt
                FROM generate_series(:start::date, (:end::date - INTERVAL '1 day'), INTERVAL '1 day') d
                LEFT JOIN login_events le ON le.tenant_id = :tenantId AND le.success = TRUE
                    AND le.created_at >= d AND le.created_at < d + INTERVAL '1 day'
                GROUP BY d
            ) days
            ORDER BY cnt DESC LIMIT 1
            """, params(tenantId, start, end), (rs, rowNum) ->
            new Object[]{rs.getObject("day", LocalDate.class), rs.getLong("cnt")});

        LocalDate bestDay = best.isEmpty() ? null : (LocalDate) best.get(0)[0];
        BigDecimal bestAmount = best.isEmpty() ? BigDecimal.ZERO : (BigDecimal) best.get(0)[1];
        LocalDate worstDay = worst.isEmpty() ? null : (LocalDate) worst.get(0)[0];
        BigDecimal worstAmount = worst.isEmpty() ? BigDecimal.ZERO : (BigDecimal) worst.get(0)[1];
        LocalDate activeDay = mostActive.isEmpty() ? null : (LocalDate) mostActive.get(0)[0];
        long activeDayLogins = mostActive.isEmpty() ? 0 : (long) mostActive.get(0)[1];

        return new Benchmarks(bestDay, bestAmount, worstDay, worstAmount, activeDay, activeDayLogins);
    }

    // ---- Drill-down: Revenue -> Day -> Transactions ------------------------

    public List<PaymentRecord> paymentsForDay(String tenantId, LocalDate day) {
        Instant start = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        Instant end = day.plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        String sql = """
            SELECT p.id, p.amount_cents, p.currency, p.status, p.description, s.plan, p.created_at
            FROM payments p
            LEFT JOIN subscriptions s ON s.id = p.subscription_id
            WHERE p.tenant_id = :tenantId AND p.created_at >= :start AND p.created_at < :end
            ORDER BY p.created_at DESC
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) -> new PaymentRecord(
            rs.getString("id"),
            toDollars(rs.getBigDecimal("amount_cents")),
            rs.getString("currency"),
            rs.getString("status"),
            rs.getString("description"),
            rs.getString("plan"),
            rs.getTimestamp("created_at").toInstant()
        ));
    }

    // ---- Drill-down: Revenue Overview -> Monthly -> Daily -> Invoices ------

    public List<MonthlyRevenuePoint> revenueByMonth(String tenantId, Instant start, Instant end) {
        String sql = """
            SELECT to_char(m, 'YYYY-MM') AS month, COALESCE(SUM(p.amount_cents), 0) AS cents
            FROM generate_series(date_trunc('month', :start::date), date_trunc('month', (:end::date - INTERVAL '1 day')), INTERVAL '1 month') m
            LEFT JOIN payments p ON p.tenant_id = :tenantId AND p.status = 'SUCCEEDED'
                AND p.created_at >= m AND p.created_at < m + INTERVAL '1 month'
            GROUP BY m
            ORDER BY m
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) ->
            new MonthlyRevenuePoint(rs.getString("month"), toDollars(rs.getBigDecimal("cents"))));
    }

    private static final java.util.Set<String> INVOICE_SORT_COLUMNS = java.util.Set.of(
        "created_at", "amount_cents", "status", "description");

    public InvoicePage invoicesForDay(String tenantId, LocalDate day, int page, int size,
                                       String sortBy, String sortDir, String status, String search) {
        Instant start = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        Instant end = day.plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();

        MapSqlParameterSource p = params(tenantId, start, end);
        StringBuilder where = new StringBuilder(
            "p.tenant_id = :tenantId AND p.created_at >= :start AND p.created_at < :end");
        if (status != null && !status.isBlank()) {
            where.append(" AND UPPER(p.status) = :status");
            p.addValue("status", status.trim().toUpperCase());
        }
        if (search != null && !search.isBlank()) {
            where.append(" AND (p.description ILIKE :search OR p.id::text ILIKE :search OR s.plan ILIKE :search)");
            p.addValue("search", "%" + search.trim() + "%");
        }

        String sortColumn = INVOICE_SORT_COLUMNS.contains(sortBy) ? sortBy : "created_at";
        String direction = "asc".equalsIgnoreCase(sortDir) ? "ASC" : "DESC";

        Long total = jdbc.queryForObject(
            "SELECT COUNT(*) FROM payments p LEFT JOIN subscriptions s ON s.id = p.subscription_id WHERE " + where,
            p, Long.class);

        p.addValue("limit", size).addValue("offset", (long) page * size);
        String sql = """
            SELECT p.id, p.amount_cents, p.currency, p.status, p.description, s.plan, p.created_at
            FROM payments p
            LEFT JOIN subscriptions s ON s.id = p.subscription_id
            WHERE %s
            ORDER BY p.%s %s
            LIMIT :limit OFFSET :offset
            """.formatted(where, sortColumn, direction);

        List<PaymentRecord> invoices = jdbc.query(sql, p, (rs, rowNum) -> new PaymentRecord(
            rs.getString("id"),
            toDollars(rs.getBigDecimal("amount_cents")),
            rs.getString("currency"),
            rs.getString("status"),
            rs.getString("description"),
            rs.getString("plan"),
            rs.getTimestamp("created_at").toInstant()
        ));

        return new InvoicePage(invoices, total == null ? 0 : total, page, size);
    }

    public InvoiceDetail invoiceById(String tenantId, String invoiceId) {
        String sql = """
            SELECT p.id, p.amount_cents, p.currency, p.status, p.description, s.plan, p.created_at,
                   s.status AS sub_status, s.current_period_start, s.current_period_end, s.canceled_at
            FROM payments p
            LEFT JOIN subscriptions s ON s.id = p.subscription_id
            WHERE p.tenant_id = :tenantId AND p.id::text = :invoiceId
            """;
        var rows = jdbc.query(sql, new MapSqlParameterSource()
            .addValue("tenantId", tenantId)
            .addValue("invoiceId", invoiceId), (rs, rowNum) -> {
            PaymentRecord payment = new PaymentRecord(
                rs.getString("id"),
                toDollars(rs.getBigDecimal("amount_cents")),
                rs.getString("currency"),
                rs.getString("status"),
                rs.getString("description"),
                rs.getString("plan"),
                rs.getTimestamp("created_at").toInstant()
            );
            SubscriptionSummary subscription = rs.getString("plan") == null ? null : new SubscriptionSummary(
                rs.getString("plan"),
                rs.getString("sub_status"),
                ts(rs, "current_period_start"),
                ts(rs, "current_period_end"),
                ts(rs, "canceled_at")
            );
            return new InvoiceDetail(payment, subscription);
        });
        return rows.isEmpty() ? null : rows.get(0);
    }

    public SubscriptionSummary currentSubscription(String tenantId) {
        var rows = jdbc.query("""
            SELECT plan, status, current_period_start, current_period_end, canceled_at
            FROM subscriptions
            WHERE tenant_id = :tenantId
            ORDER BY created_at DESC
            LIMIT 1
            """, new MapSqlParameterSource("tenantId", tenantId), (rs, rowNum) -> new SubscriptionSummary(
            rs.getString("plan"),
            rs.getString("status"),
            ts(rs, "current_period_start"),
            ts(rs, "current_period_end"),
            ts(rs, "canceled_at")
        ));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Instant ts(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    // ---- Drill-down: Users -> Day -> User -> Profile -----------------------

    public List<ActiveUserRecord> activeUsersForDay(String tenantId, LocalDate day) {
        Instant start = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        Instant end = day.plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        String sql = """
            SELECT u.id AS user_id, u.email, u.role, COUNT(le.id) AS login_count, MAX(le.created_at) AS last_login
            FROM login_events le
            JOIN users u ON u.id = le.user_id
            WHERE le.tenant_id = :tenantId AND le.success = TRUE
              AND le.created_at >= :start AND le.created_at < :end
            GROUP BY u.id, u.email, u.role
            ORDER BY login_count DESC
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) -> new ActiveUserRecord(
            rs.getString("user_id"),
            rs.getString("email"),
            rs.getString("role"),
            rs.getLong("login_count"),
            rs.getTimestamp("last_login").toInstant()
        ));
    }

    public UserProfileDetail userProfile(String tenantId, String userId, Instant start, Instant end) {
        var userRows = jdbc.query("""
            SELECT id, email, role, created_at FROM users WHERE tenant_id = :tenantId AND id = :userId
            """, new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId),
            (rs, rowNum) -> new Object[]{rs.getString("email"), rs.getString("role"), rs.getTimestamp("created_at").toInstant()});
        if (userRows.isEmpty()) return null;

        MapSqlParameterSource p = params(tenantId, start, end).addValue("userId", userId);

        long loginCount = jdbc.queryForObject("""
            SELECT COUNT(*) FROM login_events
            WHERE tenant_id = :tenantId AND user_id = :userId AND success = TRUE
              AND created_at >= :start AND created_at < :end
            """, p, Long.class);

        Instant lastLogin = jdbc.query("""
            SELECT MAX(created_at) AS last_login FROM login_events
            WHERE tenant_id = :tenantId AND user_id = :userId AND success = TRUE
            """, new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId),
            (rs, rowNum) -> { Timestamp t = rs.getTimestamp("last_login"); return t == null ? null : t.toInstant(); })
            .stream().findFirst().orElse(null);

        long ticketsCreated = jdbc.queryForObject("""
            SELECT COUNT(*) FROM tickets WHERE tenant_id = :tenantId AND created_by = :userId AND deleted_at IS NULL
            """, new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId), Long.class);

        long ticketsOpen = jdbc.queryForObject("""
            SELECT COUNT(*) FROM tickets
            WHERE tenant_id = :tenantId AND created_by = :userId AND deleted_at IS NULL
              AND status NOT IN ('RESOLVED', 'CLOSED')
            """, new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId), Long.class);

        List<LoginRecord> recentLogins = jdbc.query("""
            SELECT created_at, ip_address, user_agent, success FROM login_events
            WHERE tenant_id = :tenantId AND user_id = :userId
            ORDER BY created_at DESC LIMIT 20
            """, new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId), (rs, rowNum) ->
            new LoginRecord(rs.getTimestamp("created_at").toInstant(), rs.getString("ip_address"), rs.getString("user_agent"), rs.getBoolean("success")));

        Object[] user = userRows.get(0);
        return new UserProfileDetail(
            userId, (String) user[0], (String) user[1], (Instant) user[2],
            loginCount, lastLogin, ticketsCreated, ticketsOpen, recentLogins
        );
    }

    // ---- Drill-down: API Usage -> Endpoints -> Requests --------------------

    public List<ApiEndpointSummary> apiEndpointSummaries(String tenantId, Instant start, Instant end) {
        String sql = """
            SELECT endpoint, http_method, COUNT(*) AS cnt, AVG(response_time_ms) AS avg_ms,
                   COUNT(*) FILTER (WHERE status_code >= 400) AS error_cnt
            FROM api_request_logs
            WHERE tenant_id = :tenantId AND created_at >= :start AND created_at < :end
            GROUP BY endpoint, http_method
            ORDER BY cnt DESC
            """;
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) -> {
            long cnt = rs.getLong("cnt");
            long errCnt = rs.getLong("error_cnt");
            double errRate = cnt == 0 ? 0 : round2(100.0 * errCnt / cnt);
            Double avgMs = rs.getObject("avg_ms") == null ? null : rs.getDouble("avg_ms");
            return new ApiEndpointSummary(rs.getString("endpoint"), rs.getString("http_method"), cnt, avgMs, errCnt, errRate);
        });
    }

    public ApiRequestPage apiRequestsForEndpoint(String tenantId, String endpoint, String httpMethod,
                                                   Instant start, Instant end, int page, int size) {
        MapSqlParameterSource p = params(tenantId, start, end)
            .addValue("endpoint", endpoint)
            .addValue("httpMethod", httpMethod)
            .addValue("limit", size)
            .addValue("offset", page * size);

        long total = jdbc.queryForObject("""
            SELECT COUNT(*) FROM api_request_logs
            WHERE tenant_id = :tenantId AND endpoint = :endpoint AND http_method = :httpMethod
              AND created_at >= :start AND created_at < :end
            """, p, Long.class);

        List<ApiRequestRecord> requests = jdbc.query("""
            SELECT l.id, l.endpoint, l.http_method, l.status_code, l.response_time_ms, l.created_at, u.email
            FROM api_request_logs l
            LEFT JOIN users u ON u.id = l.user_id
            WHERE l.tenant_id = :tenantId AND l.endpoint = :endpoint AND l.http_method = :httpMethod
              AND l.created_at >= :start AND l.created_at < :end
            ORDER BY l.created_at DESC
            LIMIT :limit OFFSET :offset
            """, p, (rs, rowNum) -> new ApiRequestRecord(
            rs.getString("id"),
            rs.getString("endpoint"),
            rs.getString("http_method"),
            rs.getInt("status_code"),
            rs.getInt("response_time_ms"),
            rs.getString("email"),
            rs.getTimestamp("created_at").toInstant()
        ));

        return new ApiRequestPage(requests, total, page, size);
    }

    private static double round2(double v) {
        return BigDecimal.valueOf(v).setScale(2, java.math.RoundingMode.HALF_UP).doubleValue();
    }

    // ---- Helpers ----------------------------------------------------------

    private List<DailyPoint> dailyCount(String eventSql, String tenantId, Instant start, Instant end) {
        String sql = """
            SELECT d::date AS day, COUNT(e.ts) AS cnt
            FROM generate_series(:start::date, (:end::date - INTERVAL '1 day'), INTERVAL '1 day') d
            LEFT JOIN (%s) e ON e.ts >= d AND e.ts < d + INTERVAL '1 day'
            GROUP BY d
            ORDER BY d
            """.formatted(eventSql);
        return jdbc.query(sql, params(tenantId, start, end), (rs, rowNum) ->
            new DailyPoint(rs.getObject("day", LocalDate.class), rs.getLong("cnt")));
    }

    private static BigDecimal toDollars(BigDecimal cents) {
        if (cents == null) return BigDecimal.ZERO;
        return cents.movePointLeft(2).setScale(2, java.math.RoundingMode.HALF_UP);
    }
}