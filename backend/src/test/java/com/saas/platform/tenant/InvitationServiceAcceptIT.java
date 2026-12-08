package com.saas.platform.tenant;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.tenant.InvitationService.AcceptInvitationResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

public class InvitationServiceAcceptIT extends AbstractIntegrationTest {
    @Autowired private TestRestTemplate restTemplate;
    @Autowired private InvitationService invitationService;
    @Autowired private DataSource dataSource;
    @Autowired private PasswordEncoder passwordEncoder;

    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("TRUNCATE TABLE organization_invites, memberships, accounts, users, tenants CASCADE");
    }

    @Test
    void existingUserInvitationCreatesMembershipAndAcceptedStatusTransactionally() {
        seedTenant("tenant-a", "Tenant A");
        seedTenant("tenant-b", "Tenant B");
        UUID accountId = seedAccount("existing@example.com", "password123");
        seedMembership(accountId, "tenant-a", "OWNER");
        String token = seedInvite("tenant-b", "existing@example.com", "AGENT", "PENDING", Instant.now().plus(7, ChronoUnit.DAYS));

        AcceptInvitationResponse response = invitationService.accept(token,
                new JwtAuthentication(accountId, null, null, "existing@example.com", null), null);

        assertThat(response.workspaceId()).isEqualTo("tenant-b");
        assertThat(response.membershipId()).isNotNull();
        assertThat(response.activeMemberCount()).isEqualTo(1);
        assertThat(countAccountsByEmail("existing@example.com")).isEqualTo(1);
        assertThat(countActiveMemberships("tenant-b")).isEqualTo(1);
        assertThat(inviteStatus(token)).isEqualTo("ACCEPTED");
    }

    @Test
    void acceptingSameInvitationTwiceReturnsExistingMembershipWithoutDuplicates() {
        seedTenant("tenant-b", "Tenant B");
        UUID accountId = seedAccount("repeat@example.com", "password123");
        String token = seedInvite("tenant-b", "repeat@example.com", "USER", "PENDING", Instant.now().plus(7, ChronoUnit.DAYS));
        JwtAuthentication principal = new JwtAuthentication(accountId, null, null, "repeat@example.com", null);

        AcceptInvitationResponse first = invitationService.accept(token, principal, null);
        AcceptInvitationResponse second = invitationService.accept(token, principal, null);

        assertThat(second.membershipId()).isEqualTo(first.membershipId());
        assertThat(countAccountsByEmail("repeat@example.com")).isEqualTo(1);
        assertThat(countActiveMemberships("tenant-b")).isEqualTo(1);
    }

    @Test
    void wrongLoggedInAccountCannotAcceptInvitation() {
        seedTenant("tenant-b", "Tenant B");
        UUID accountId = seedAccount("wrong@example.com", "password123");
        String token = seedInvite("tenant-b", "invited@example.com", "USER", "PENDING", Instant.now().plus(7, ChronoUnit.DAYS));

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                invitationService.accept(token, new JwtAuthentication(accountId, null, null, "wrong@example.com", null), null))
            .hasMessageContaining("another email address");
        assertThat(countActiveMemberships("tenant-b")).isZero();
    }

    @Test
    void revokedAndExpiredInvitationsCannotBeAccepted() {
        seedTenant("tenant-b", "Tenant B");
        UUID accountId = seedAccount("blocked@example.com", "password123");
        String revoked = seedInvite("tenant-b", "blocked@example.com", "USER", "REVOKED", Instant.now().plus(7, ChronoUnit.DAYS));
        String expired = seedInvite("tenant-b", "blocked@example.com", "USER", "PENDING", Instant.now().minus(1, ChronoUnit.DAYS));
        JwtAuthentication principal = new JwtAuthentication(accountId, null, null, "blocked@example.com", null);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> invitationService.accept(revoked, principal, null))
            .hasMessageContaining("Invitation revoked");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> invitationService.accept(expired, principal, null))
            .hasMessageContaining("Invitation expired");
        assertThat(countActiveMemberships("tenant-b")).isZero();
    }

    @Test
    void duplicatePendingInvitationReturnsConflict() {
        seedTenant("tenant-b", "Tenant B");
        UUID ownerAccount = seedAccount("owner@example.com", "password123");
        UUID ownerUser = seedMembership(ownerAccount, "tenant-b", "OWNER");
        seedInvite("tenant-b", "pending@example.com", "USER", "PENDING", Instant.now().plus(7, ChronoUnit.DAYS));

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                invitationService.createInvite("tenant-b", "pending@example.com", "USER",
                        new JwtAuthentication(ownerAccount, ownerUser, "tenant-b", "owner@example.com", "OWNER")))
            .hasMessageContaining("An invitation has already been sent.");
    }

    private void seedTenant(String id, String name) {
        jdbc.update("INSERT INTO tenants (id, name, plan) VALUES (?, ?, ?)", id, name, "STARTER");
    }

    private String seedInvite(String tenantId, String email, String role, String status, Instant expiresAt) {
        String token = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO organization_invites (id, tenant_id, email, role, hashed_token, status, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), tenantId, email, role, hash(token), status, java.sql.Timestamp.from(expiresAt));
        return token;
    }

    private UUID seedAccount(String email, String rawPassword) {
        UUID accountId = UUID.randomUUID();
        jdbc.update("INSERT INTO accounts (id, email, password_hash) VALUES (?, ?, ?)",
                accountId, email, passwordEncoder.encode(rawPassword));
        return accountId;
    }

    private UUID seedMembership(UUID accountId, String tenantId, String role) {
        UUID userId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, tenant_id, email, password_hash, role)
                VALUES (?, ?, (SELECT email FROM accounts WHERE id = ?), (SELECT password_hash FROM accounts WHERE id = ?), ?)
                """, userId, tenantId, accountId, accountId, role);
        jdbc.update("INSERT INTO memberships (account_id, tenant_id, user_id, role) VALUES (?, ?, ?, ?)",
                accountId, tenantId, userId, role);
        return userId;
    }

    private long countAccountsByEmail(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM accounts WHERE email = ?", Long.class, email);
    }

    private long countActiveMemberships(String tenantId) {
        return jdbc.queryForObject("SELECT count(*) FROM memberships WHERE tenant_id = ? AND status = 'ACTIVE'", Long.class, tenantId);
    }

    private String inviteStatus(String token) {
        return jdbc.queryForObject("SELECT status FROM organization_invites WHERE hashed_token = ?", String.class, hash(token));
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
