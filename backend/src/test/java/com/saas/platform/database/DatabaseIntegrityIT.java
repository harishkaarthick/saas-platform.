package com.saas.platform.database;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseIntegrityIT extends AbstractIntegrationTest {
    @Test
    void appliesEveryVersionedMigrationAndMapsCredentialVersionOnAccounts() {
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from flyway_schema_history where success = true", Integer.class))
                .isEqualTo(23);
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from information_schema.columns
                where table_schema = 'public' and table_name = 'accounts'
                  and column_name = 'credential_version' and is_nullable = 'NO'
                """, Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                select column_default from information_schema.columns
                where table_schema = 'public' and table_name = 'memberships' and column_name = 'role'
                """, String.class)).contains("USER");
    }

    @Test
    void enforcesUniqueConstraintsIndexesAndCascadeDeletes() {
        var owner = testDataFactory.owner("db-workspace");

        assertThat(jdbcTemplate.queryForObject("select count(*) from pg_indexes where indexname = 'idx_memberships_tenant'", Integer.class))
                .isEqualTo(1);
        assertThatThrownBy(() -> jdbcTemplate.update(
                "insert into accounts (id, email, password_hash) values (?, ?, ?)",
                UUID.randomUUID(), owner.getAccount().getEmail(), "hash"))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject("select count(*) from memberships where tenant_id = 'db-workspace'", Integer.class))
                .isEqualTo(1);
        jdbcTemplate.update("delete from tenants where id = 'db-workspace'");
        assertThat(jdbcTemplate.queryForObject("select count(*) from memberships where tenant_id = 'db-workspace'", Integer.class))
                .isZero();
    }
}
