package com.saas.platform.auth;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

public class AuthControllerIT extends AbstractIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        new JdbcTemplate(dataSource).execute("TRUNCATE TABLE memberships, accounts, users, tenants CASCADE");
    }

    @Test
    void shouldLoginExistingAccountWithEmailCaseAndWhitespaceDifferences() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO tenants (id, name, plan) VALUES (?, ?, ?)", "tenant-a", "Tenant A", "STARTER");
        UUID accountId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO accounts (id, email, password_hash, first_name, last_name, email_verified)
                VALUES (?, ?, ?, ?, ?, TRUE)
                """,
                accountId, "owner@example.com", passwordEncoder.encode("password123"), "Test", "User");
        UUID userId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, tenant_id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, userId, "tenant-a", "owner@example.com", passwordEncoder.encode("password123"),
                "OWNER", "Test", "User");
        jdbc.update("""
                INSERT INTO memberships (account_id, tenant_id, user_id, role)
                VALUES (?, ?, ?, ?)
                """,
                accountId, "tenant-a", userId, "OWNER");

        ResponseEntity<Map> response = restTemplate.postForEntity("/api/auth/login",
                Map.of("email", " Owner@Example.com ", "password", "password123"),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody()).containsKey("token");
        assertThat(response.getBody().get("userId")).isEqualTo(userId.toString());
        assertThat(response.getBody().get("needsWorkspaceSelection")).isEqualTo(false);
    }

    @Test
    void shouldOfferWorkspaceSwitcherWhenAccountHasMultipleMemberships() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO tenants (id, name, plan) VALUES (?, ?, ?)", "tenant-a", "Tenant A", "STARTER");
        jdbc.update("INSERT INTO tenants (id, name, plan) VALUES (?, ?, ?)", "tenant-b", "Tenant B", "STARTER");
        UUID accountId = UUID.randomUUID();
        jdbc.update("INSERT INTO accounts (id, email, password_hash, email_verified) VALUES (?, ?, ?, TRUE)",
                accountId, "multi@example.com", passwordEncoder.encode("password123"));
        for (String tenantId : new String[]{"tenant-a", "tenant-b"}) {
            UUID userId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO users (id, tenant_id, email, password_hash, role)
                    VALUES (?, ?, ?, ?, ?)
                    """, userId, tenantId, "multi@example.com", passwordEncoder.encode("password123"), "USER");
            jdbc.update("INSERT INTO memberships (account_id, tenant_id, user_id, role) VALUES (?, ?, ?, ?)",
                    accountId, tenantId, userId, "USER");
        }

        ResponseEntity<Map> response = restTemplate.postForEntity("/api/auth/login",
                Map.of("email", "multi@example.com", "password", "password123"),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("needsWorkspaceSelection")).isEqualTo(true);
        assertThat((java.util.List<?>) response.getBody().get("workspaces")).hasSize(2);
        assertThat(response.getBody().get("userId")).isNull();
    }

    @Test
    void shouldStoreRegisterWorkspaceEmailNormalizedAndRejectDuplicateAccountEmail() {
        ResponseEntity<Map> signup = restTemplate.postForEntity("/api/auth/register-workspace",
                Map.of("tenantId", "tenant-a", "tenantName", "Tenant A", "email", " Owner@Example.com ",
                        "password", "password123", "firstName", "Test", "lastName", "User"),
                Map.class);

        ResponseEntity<String> duplicate = restTemplate.postForEntity("/api/auth/register-workspace",
                Map.of("tenantId", "tenant-b", "tenantName", "Tenant B", "email", "owner@example.com",
                        "password", "password123", "firstName", "Test", "lastName", "User"),
                String.class);

        assertThat(signup.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(signup.getBody()).isNotNull();
        assertThat(signup.getBody().get("email")).isEqualTo("owner@example.com");
        assertThat(signup.getBody().get("verificationRequired")).isEqualTo(true);
        assertThat(new JdbcTemplate(dataSource).queryForObject(
                "select email_verified from accounts where email = 'owner@example.com'", Boolean.class)).isFalse();
        assertThat(duplicate.getStatusCode().is4xxClientError()).isTrue();
    }
}
