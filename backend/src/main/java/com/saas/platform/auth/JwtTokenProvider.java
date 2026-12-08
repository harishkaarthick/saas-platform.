package com.saas.platform.auth;

import com.saas.platform.account.Account;
import com.saas.platform.account.Membership;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

/**
 * Issues two kinds of tokens now that Account and Workspace(Tenant) are decoupled:
 *
 *  - "account-only" token: account_id, email, and credential version. Issued after login
 *    when the account belongs to zero or 2+ workspaces. Only usable against the
 *    workspace-switcher endpoints (GET /api/v1/workspaces,
 *    POST /api/v1/workspaces/{id}/select) - not against any tenant-scoped API,
 *    since it carries no tenantId/role/userId.
 *  - "workspace-scoped" token: account_id + the legacy tenantId/userId/role claims,
 *    resolved from a specific Membership. This is what every existing tenant-scoped
 *    controller/filter (TenantContext, tenantFilter, principal.tenantId(),
 *    principal.userId(), hasRole(...)) keeps consuming completely unchanged.
 */
@Component
public class JwtTokenProvider {

    private final SecretKey key;
    private final long expirationMs;

    public JwtTokenProvider(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.expiration-ms:900000}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    /** Account-only token: no workspace selected yet. */
    public String generateAccountToken(Account account) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
            .subject(account.getId().toString())
            .claim("accountId", account.getId().toString())
            .claim("email", account.getEmail())
            .claim("credentialVersion", account.getCredentialVersion())
            .issuedAt(now)
            .expiration(expiry)
            .signWith(key)
            .compact();
    }

    /** Workspace-scoped token: account_id plus the resolved tenant/user/role for one Membership. */
    public String generateWorkspaceToken(Membership membership) {
        Account account = membership.getAccount();
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
            .subject(account.getId().toString())
            .claim("accountId", account.getId().toString())
            .claim("userId", membership.getUser().getId().toString())
            .claim("selectedWorkspaceId", membership.getTenant().getId())
            .claim("email", account.getEmail())
            .claim("credentialVersion", account.getCredentialVersion())
            .claim("role", membership.getRole().name())
            .issuedAt(now)
            .expiration(expiry)
            .signWith(key)
            .compact();
    }

    public JwtAuthentication parseToken(String token) {
        Claims claims = Jwts.parser()
            .verifyWith(key)
            .build()
            .parseSignedClaims(token)
            .getPayload();

        String accountId = claims.get("accountId", String.class);
        if (accountId == null || accountId.isBlank()) {
            throw new IllegalArgumentException("JWT is missing accountId claim");
        }
        String userId = claims.get("userId", String.class);
        return new JwtAuthentication(
            UUID.fromString(accountId),
            userId == null ? null : UUID.fromString(userId),
            claims.get("selectedWorkspaceId", String.class),
            claims.get("email", String.class),
            claims.get("role", String.class),
            claims.get("credentialVersion", Integer.class) == null
                    ? 0 : claims.get("credentialVersion", Integer.class)
        );
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parser().verifyWith(key).build().parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * accountId is always present. userId/tenantId/role are null on an account-only
     * token (pre workspace-selection) and non-null on a workspace-scoped token.
     * userId()/tenantId()/role() keep the same accessor shapes the pre-refactor
     * codebase already calls everywhere, so existing tenant-scoped code needs no change.
     */
    public record JwtAuthentication(UUID accountId, UUID userId, String selectedWorkspaceId, String email, String role,
                                    int credentialVersion) {
        public JwtAuthentication(UUID accountId, UUID userId, String selectedWorkspaceId, String email, String role) {
            this(accountId, userId, selectedWorkspaceId, email, role, 0);
        }

        public boolean hasWorkspaceContext() {
            return selectedWorkspaceId != null && userId != null;
        }

        public String tenantId() {
            return selectedWorkspaceId;
        }
    }
}
