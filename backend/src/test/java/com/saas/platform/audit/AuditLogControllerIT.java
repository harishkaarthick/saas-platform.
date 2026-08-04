package com.saas.platform.audit;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class AuditLogControllerIT extends AbstractIntegrationTest {
    @Autowired TestRestTemplate restTemplate;
    @Autowired DataSource dataSource;

    @BeforeEach void setUp() {
        new JdbcTemplate(dataSource).execute("TRUNCATE TABLE memberships, accounts, audit_logs, workspace_settings, tickets, users, tenants CASCADE");
    }

    @Test
    void shouldListOnlyCurrentTenantAuditLogsWithFilters() {
        String tokenA = signup("tenant-a", "owner@a.example.com");
        signup("tenant-b", "owner@b.example.com");
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO audit_logs(tenant_id, action, entity_type, ip_address) VALUES ('tenant-a','UPDATED_ORG','TENANT','10.0.0.1')");
        jdbc.update("INSERT INTO audit_logs(tenant_id, action, entity_type, ip_address) VALUES ('tenant-b','UPDATED_ORG','TENANT','10.0.0.2')");

        ResponseEntity<String> response = restTemplate.exchange("/api/v1/audit-logs?action=UPDATED&entityType=TENANT",
                HttpMethod.GET, new HttpEntity<>(bearer(tokenA)), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("10.0.0.1").doesNotContain("10.0.0.2");
    }

    private String signup(String tenantId, String email) {
        ResponseEntity<Map> response = restTemplate.postForEntity("/api/auth/signup",
                Map.of("tenantId", tenantId, "tenantName", tenantId, "email", email, "password", "password123", "firstName", "Test", "lastName", "User"), Map.class);
        return (String) response.getBody().get("token");
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
