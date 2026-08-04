package com.saas.platform.billing;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;

/**
 * Thin DAO (not a Spring Data interface) because the one operation needed here
 * is a native upsert on the (tenant_id, cycle_start, usage_type) unique key
 * defined in V16__billing_lifecycle.sql - JPA has no clean derived-query
 * equivalent for "insert or update the quantity" without a prior SELECT.
 */
@Repository
public class UsageCycleSnapshotRepository {
    private final JdbcTemplate jdbcTemplate;

    public UsageCycleSnapshotRepository(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    public void upsert(String tenantId, Instant cycleStart, Instant cycleEnd, String usageType, long quantity) {
        jdbcTemplate.update("""
            INSERT INTO usage_cycle_snapshots (tenant_id, cycle_start, cycle_end, usage_type, quantity, computed_at)
            VALUES (?, ?, ?, ?, ?, now())
            ON CONFLICT (tenant_id, cycle_start, usage_type)
            DO UPDATE SET quantity = EXCLUDED.quantity, cycle_end = EXCLUDED.cycle_end, computed_at = now()
            """,
            tenantId, Timestamp.from(cycleStart), Timestamp.from(cycleEnd), usageType, quantity);
    }
}
