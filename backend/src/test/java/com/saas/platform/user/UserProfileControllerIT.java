package com.saas.platform.user;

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

public class UserProfileControllerIT extends AbstractIntegrationTest {
    @Autowired TestRestTemplate restTemplate;
    @Autowired DataSource dataSource;

    @BeforeEach void setUp() {
        new JdbcTemplate(dataSource).execute("TRUNCATE TABLE memberships, accounts, audit_logs, workspace_settings, tickets, users, tenants CASCADE");
    }

    @Test
    void shouldReturnAndUpdateCurrentUserProfile() {
        String token = signup("tenant-a", "owner@a.example.com");
        ResponseEntity<String> updated = restTemplate.exchange("/api/v1/profile", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("firstName", "Maya", "lastName", "Owner"), bearer(token)), String.class);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody()).contains("Maya", "Owner", "owner@a.example.com");
    }

    @Test
    void shouldRequireCurrentPasswordForPasswordChange() {
        String token = signup("tenant-a", "owner@a.example.com");
        ResponseEntity<String> response = restTemplate.exchange("/api/v1/profile", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("newPassword", "newpassword123"), bearer(token)), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private String signup(String tenantId, String email) {
        return (String) restTemplate.postForEntity("/api/auth/signup",
                Map.of("tenantId", tenantId, "tenantName", tenantId, "email", email, "password", "password123", "firstName", "Test", "lastName", "User"), Map.class).getBody().get("token");
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
