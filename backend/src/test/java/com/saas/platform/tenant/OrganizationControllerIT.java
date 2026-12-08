package com.saas.platform.tenant;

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

public class OrganizationControllerIT extends AbstractIntegrationTest {
    @Autowired TestRestTemplate restTemplate;
    @Autowired DataSource dataSource;

    @BeforeEach void setUp() {
        new JdbcTemplate(dataSource).execute("TRUNCATE TABLE memberships, accounts, audit_logs, workspace_settings, tickets, users, tenants CASCADE");
    }

    @Test
    void shouldReturnAndUpdateCurrentTenantOrganizationAndMembers() {
        String token = signup("tenant-a", "owner@a.example.com");
        ResponseEntity<String> updated = restTemplate.exchange("/api/v1/organization", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("name", "Tenant Prime", "plan", "PRO", "billingEmail", "billing@example.com"), bearer(token)), String.class);
        ResponseEntity<String> members = restTemplate.exchange("/api/v1/organization/members", HttpMethod.GET,
                new HttpEntity<>(bearer(token)), String.class);

        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody()).contains("Tenant Prime", "FREE", "billing@example.com");
        assertThat(members.getBody()).contains("owner@a.example.com");
    }

    @Test
    void workspaceSwitcherAndOrganizationExposeTheSameTenantNameAndPlanSource() {
        String token = signup("tenant-consistent", "owner@consistent.example.com");
        HttpEntity<Void> request = new HttpEntity<>(bearer(token));

        ResponseEntity<String> organization = restTemplate.exchange("/api/v1/organization", HttpMethod.GET, request, String.class);
        ResponseEntity<String> workspaces = restTemplate.exchange("/api/v1/workspaces", HttpMethod.GET, request, String.class);

        assertThat(organization.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(workspaces.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(organization.getBody()).contains("tenant-consistent", "\"plan\":\"FREE\"");
        assertThat(workspaces.getBody()).contains("tenant-consistent", "tenant-consistent");
    }

    @Test
    void deactivationRequiresTheWorkspaceNameAndWritesAnAuditRecord() {
        String token = signup("tenant-danger", "owner@danger.example.com");
        ResponseEntity<String> wrongName = restTemplate.exchange("/api/v1/organization", HttpMethod.DELETE,
                new HttpEntity<>(Map.of("confirmationName", "wrong"), bearer(token)), String.class);
        ResponseEntity<String> deactivated = restTemplate.exchange("/api/v1/organization", HttpMethod.DELETE,
                new HttpEntity<>(Map.of("confirmationName", "Workspace tenant-danger"), bearer(token)), String.class);
        long auditCount = new JdbcTemplate(dataSource).queryForObject(
                "SELECT count(*) FROM audit_logs WHERE tenant_id='tenant-danger' AND action='WORKSPACE_DEACTIVATED'", Long.class);

        assertThat(wrongName.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(deactivated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(auditCount).isGreaterThanOrEqualTo(1);
    }

    private String signup(String tenantId, String email) {
        return testJwtFactoryToken(tenantId, email);
    }

    private String testJwtFactoryToken(String tenantId, String email) {
        var membership = testDataFactory.membership(tenantId, email, com.saas.platform.user.UserRole.OWNER);
        return testJwtFactory.workspaceToken(membership);
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
