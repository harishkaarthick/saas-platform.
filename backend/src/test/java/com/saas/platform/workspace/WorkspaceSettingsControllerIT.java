package com.saas.platform.workspace;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class WorkspaceSettingsControllerIT extends AbstractIntegrationTest {
    @Autowired TestRestTemplate restTemplate;
    @Autowired DataSource dataSource;

    @BeforeEach void setUp() {
        new JdbcTemplate(dataSource).execute("TRUNCATE TABLE memberships, accounts, audit_logs, workspace_settings, tickets, users, tenants CASCADE");
    }

    @Test
    void shouldCreateDefaultsAndUpdateTenantScopedSettings() {
        var owner = testDataFactory.owner("tenant-a");
        String token = testJwtFactory.workspaceToken(owner);
        ResponseEntity<String> defaults = restTemplate.exchange("/api/v1/workspace-settings", HttpMethod.GET,
                new HttpEntity<>(bearer(token)), String.class);
        ResponseEntity<String> updated = restTemplate.exchange("/api/v1/workspace-settings", HttpMethod.PUT,
                new HttpEntity<>(Map.of("timezone", "Asia/Kolkata", "supportSender", "help@example.com", "dataRetentionDays", 180), bearer(token)), String.class);

        assertThat(defaults.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody()).contains("Asia/Kolkata", "help@example.com", "180");
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
