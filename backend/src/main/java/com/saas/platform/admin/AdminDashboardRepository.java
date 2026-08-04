package com.saas.platform.admin;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

@Repository
public class AdminDashboardRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public AdminDashboardRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<AdminDashboardController.TicketStatusMetrics> getTicketStatusMetrics(String tenantId) {
        String sql = """
            SELECT 
                t.status,
                COUNT(*) as count,
                COUNT(*) FILTER (WHERE t.created_at > NOW() - INTERVAL '24 hours') as last_24h,
                COALESCE(AVG(EXTRACT(EPOCH FROM (COALESCE(t.resolved_at, NOW()) - t.created_at))/3600), 0) as avg_hours_open
            FROM tickets t
            WHERE t.tenant_id = :tenantId
            GROUP BY t.status
            """;

        return jdbcTemplate.query(sql, new MapSqlParameterSource("tenantId", tenantId),
            (rs, rowNum) -> new AdminDashboardController.TicketStatusMetrics(
                rs.getString("status"),
                rs.getLong("count"),
                rs.getLong("last_24h"),
                rs.getBigDecimal("avg_hours_open")
            ));
    }

    public List<AdminDashboardController.AiUsageMetrics> getAiUsageMetrics(String tenantId, int days) {
        String sql = """
            SELECT 
                DATE_TRUNC('day', aj.created_at)::date as day,
                aj.job_type,
                COUNT(*) as request_count,
                COALESCE(AVG(aj.tokens_used), 0) as avg_tokens,
                COALESCE(SUM(aj.cost_cents), 0) as total_cost_cents,
                COUNT(*) FILTER (WHERE aj.status = 'FAILED') as failure_count
            FROM ai_jobs aj
            WHERE aj.tenant_id = :tenantId
              AND aj.created_at > NOW() - make_interval(days => :days)
            GROUP BY DATE_TRUNC('day', aj.created_at), aj.job_type
            ORDER BY day DESC, job_type
            """;

        return jdbcTemplate.query(sql,
            new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("days", days),
            (rs, rowNum) -> new AdminDashboardController.AiUsageMetrics(
                rs.getObject("day", LocalDate.class),
                rs.getString("job_type"),
                rs.getLong("request_count"),
                rs.getDouble("avg_tokens"),
                rs.getBigDecimal("total_cost_cents"),
                rs.getLong("failure_count")
            ));
    }

    public List<AdminDashboardController.SentimentDistribution> getSentimentDistribution(String tenantId) {
        String sql = """
            SELECT 
                t.sentiment,
                COUNT(*) as count,
                ROUND(COUNT(*) * 100.0 / NULLIF(SUM(COUNT(*)) OVER (), 0), 2) as percentage
            FROM tickets t
            WHERE t.tenant_id = :tenantId
              AND t.sentiment IS NOT NULL
              AND t.created_at > NOW() - INTERVAL '30 days'
            GROUP BY t.sentiment
            """;

        return jdbcTemplate.query(sql, new MapSqlParameterSource("tenantId", tenantId),
            (rs, rowNum) -> new AdminDashboardController.SentimentDistribution(
                rs.getString("sentiment"),
                rs.getLong("count"),
                rs.getBigDecimal("percentage")
            ));
    }

    public List<AdminDashboardController.AgentLeaderboardEntry> getAgentLeaderboard(String tenantId) {
        String sql = """
            WITH first_responses AS (
                SELECT DISTINCT ON (ticket_id)
                    ticket_id,
                    created_at,
                    created_by
                FROM ticket_messages
                WHERE tenant_id = :tenantId
                ORDER BY ticket_id, created_at ASC
            )
            SELECT 
                u.id as agent_id,
                u.email as agent_email,
                COUNT(DISTINCT t.id) as tickets_handled,
                COALESCE(AVG(EXTRACT(EPOCH FROM (fr.created_at - t.created_at))/60), 0) as avg_first_response_minutes,
                COUNT(DISTINCT t.id) FILTER (WHERE t.status = 'RESOLVED' AND t.resolved_at IS NOT NULL) as resolved_count,
                ROUND(COUNT(DISTINCT t.id) FILTER (WHERE t.status = 'RESOLVED') * 100.0 / NULLIF(COUNT(DISTINCT t.id), 0), 2) as resolution_rate
            FROM users u
            LEFT JOIN tickets t ON t.assigned_to = u.id AND t.tenant_id = :tenantId AND t.created_at > NOW() - INTERVAL '30 days'
            LEFT JOIN first_responses fr ON fr.ticket_id = t.id
            WHERE u.tenant_id = :tenantId
              AND u.role IN ('AGENT', 'ADMIN')
            GROUP BY u.id, u.email
            HAVING COUNT(DISTINCT t.id) > 0
            ORDER BY avg_first_response_minutes ASC
            """;

        return jdbcTemplate.query(sql, new MapSqlParameterSource("tenantId", tenantId),
            (rs, rowNum) -> new AdminDashboardController.AgentLeaderboardEntry(
                rs.getString("agent_id"),
                rs.getString("agent_email"),
                rs.getLong("tickets_handled"),
                rs.getDouble("avg_first_response_minutes"),
                0.0,
                rs.getLong("resolved_count"),
                rs.getBigDecimal("resolution_rate")
            ));
    }
}
