package com.saas.platform.auth;

import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class RefreshSessionService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long TOKEN_LIFETIME_SECONDS = 30L * 24 * 60 * 60;
    private static final long FAMILY_LIFETIME_SECONDS = 90L * 24 * 60 * 60;

    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final MembershipRepository memberships;
    private final JwtTokenProvider jwtTokenProvider;
    private final String cookieName;
    private final boolean cookieSecure;
    private final String cookieSameSite;

    public RefreshSessionService(JdbcTemplate jdbc, AccountRepository accounts, MembershipRepository memberships,
                                 JwtTokenProvider jwtTokenProvider,
                                 @Value("${app.auth.refresh-cookie-name:NEXORA_REFRESH}") String cookieName,
                                 @Value("${app.auth.refresh-cookie-secure:false}") boolean cookieSecure,
                                 @Value("${app.auth.refresh-cookie-same-site:Lax}") String cookieSameSite) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.memberships = memberships;
        this.jwtTokenProvider = jwtTokenProvider;
        this.cookieName = cookieName;
        this.cookieSecure = cookieSecure;
        this.cookieSameSite = cookieSameSite;
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public SessionTokens create(Account account, Membership membership) {
        Instant now = Instant.now();
        UUID familyId = UUID.randomUUID();
        return insertToken(account, membership, familyId, now.plusSeconds(FAMILY_LIFETIME_SECONDS), null);
    }

    /** Rotate a session and set its current workspace during workspace selection or invitation acceptance. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public SessionTokens switchWorkspace(String rawToken, Membership membership) {
        if (rawToken == null || rawToken.isBlank()) {
            UUID familyId = UUID.randomUUID();
            return insertToken(membership.getAccount(), membership, familyId,
                    Instant.now().plusSeconds(FAMILY_LIFETIME_SECONDS), null);
        }
        return rotate(rawToken, membership);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public SessionTokens rotate(String rawToken) {
        return rotate(rawToken, null);
    }

    private SessionTokens rotate(String rawToken, Membership requestedMembership) {
        if (rawToken == null || rawToken.isBlank()) throw unauthorized();
        String tokenHash = hash(rawToken);
        TokenRecord token = jdbc.query(
                "SELECT id, family_id, account_id, workspace_id, credential_version, expires_at, family_expires_at, used_at, revoked_at " +
                        "FROM auth_refresh_tokens WHERE token_hash = ?",
                statement -> statement.setString(1, tokenHash),
                resultSet -> resultSet.next() ? new TokenRecord(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getObject("family_id", UUID.class),
                        resultSet.getObject("account_id", UUID.class),
                        resultSet.getString("workspace_id"),
                        resultSet.getInt("credential_version"),
                        resultSet.getTimestamp("expires_at").toInstant(),
                        resultSet.getTimestamp("family_expires_at").toInstant(),
                        resultSet.getTimestamp("used_at") == null ? null : resultSet.getTimestamp("used_at").toInstant(),
                        resultSet.getTimestamp("revoked_at") == null ? null : resultSet.getTimestamp("revoked_at").toInstant()) : null);
        if (token == null) throw unauthorized();
        TokenRecord initialToken = token;

        // A family-level transaction advisory lock serializes concurrent refreshes,
        // even when their cookie values come from different generations in the same family.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                statement -> statement.setString(1, initialToken.familyId().toString()),
                (org.springframework.jdbc.core.ResultSetExtractor<Boolean>) resultSet -> resultSet.next());
        token = jdbc.query(
                "SELECT id, family_id, account_id, workspace_id, credential_version, expires_at, family_expires_at, used_at, revoked_at " +
                        "FROM auth_refresh_tokens WHERE id = ? FOR UPDATE",
                statement -> statement.setObject(1, initialToken.id()),
                resultSet -> resultSet.next() ? new TokenRecord(
                        resultSet.getObject("id", UUID.class), resultSet.getObject("family_id", UUID.class),
                        resultSet.getObject("account_id", UUID.class), resultSet.getString("workspace_id"),
                        resultSet.getInt("credential_version"), resultSet.getTimestamp("expires_at").toInstant(),
                        resultSet.getTimestamp("family_expires_at").toInstant(),
                        resultSet.getTimestamp("used_at") == null ? null : resultSet.getTimestamp("used_at").toInstant(),
                        resultSet.getTimestamp("revoked_at") == null ? null : resultSet.getTimestamp("revoked_at").toInstant()) : null);
        if (token == null) throw unauthorized();

        Instant now = Instant.now();
        if (token.usedAt() != null) {
            revokeFamily(token.familyId(), now);
            throw unauthorized();
        }
        if (token.revokedAt() != null) throw unauthorized();
        if (!token.expiresAt().isAfter(now) || !token.familyExpiresAt().isAfter(now)) {
            revokeFamily(token.familyId(), now);
            throw unauthorized();
        }

        Account account = accounts.findById(token.accountId()).orElseThrow(RefreshSessionService::unauthorized);
        if (account.getCredentialVersion() != token.credentialVersion()
                || account.getLockedAt() != null || account.getSuspendedAt() != null) {
            revokeFamily(token.familyId(), now);
            throw unauthorized();
        }

        Membership membership = requestedMembership;
        if (membership != null && !membership.getAccount().getId().equals(account.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Workspace does not belong to this account");
        }
        if (membership != null) {
            membership = memberships.findByAccountIdAndTenantId(account.getId(), membership.getTenant().getId())
                    .filter(candidate -> "ACTIVE".equals(candidate.getStatus()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Workspace membership is no longer active"));
        }
        String workspaceId = membership == null ? token.workspaceId() : membership.getTenant().getId();
        if (workspaceId != null) {
            membership = memberships.findByAccountIdAndTenantId(account.getId(), workspaceId)
                    .filter(candidate -> "ACTIVE".equals(candidate.getStatus()))
                    .orElse(null);
            if (membership == null) {
                revokeFamily(token.familyId(), now);
                throw unauthorized();
            }
        }

        UUID newId = UUID.randomUUID();
        // The replaced_by FK is immediate. Insert the referenced replacement first,
        // then mark this token used and point it at the new row in the same transaction.
        SessionTokens replacement = insertToken(account, membership, token.familyId(),
                token.familyExpiresAt(), newId);
        int updated = jdbc.update("UPDATE auth_refresh_tokens SET used_at = ?, replaced_by = ? " +
                        "WHERE id = ? AND used_at IS NULL AND revoked_at IS NULL",
                Timestamp.from(now), newId, token.id());
        if (updated != 1) throw unauthorized();
        return replacement;
    }

    private SessionTokens insertToken(Account account, Membership membership, UUID familyId,
                                      Instant familyExpiresAt, UUID replacedTokenId) {
        Instant now = Instant.now();
        Instant familyExpiry = familyExpiresAt;
        Instant expiresAt = min(now.plusSeconds(TOKEN_LIFETIME_SECONDS), familyExpiry);
        if (!expiresAt.isAfter(now)) throw unauthorized();
        Instant accessExpiresAt = min(now.plusMillis(jwtTokenProvider.getExpirationMs()), expiresAt);

        UUID tokenId = replacedTokenId == null ? UUID.randomUUID() : replacedTokenId;
        String rawToken = newRefreshToken();
        jdbc.update("""
                INSERT INTO auth_refresh_tokens
                  (id, family_id, account_id, workspace_id, credential_version, token_hash, expires_at, family_expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, tokenId, familyId, account.getId(), membership == null ? null : membership.getTenant().getId(),
                account.getCredentialVersion(), hash(rawToken), Timestamp.from(expiresAt), Timestamp.from(familyExpiry));

        String accessToken = membership == null
                ? jwtTokenProvider.generateAccountToken(account)
                : jwtTokenProvider.generateWorkspaceToken(membership);
        List<Membership> activeMemberships = memberships.findByAccountId(account.getId()).stream()
                .filter(item -> "ACTIVE".equals(item.getStatus())).toList();
        return new SessionTokens(accessToken, rawToken, accessExpiresAt,
                expiresAt, account, membership, activeMemberships);
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return;
        jdbc.update("UPDATE auth_refresh_tokens SET revoked_at = ? WHERE family_id = " +
                        "(SELECT family_id FROM auth_refresh_tokens WHERE token_hash = ?) AND revoked_at IS NULL",
                Timestamp.from(Instant.now()), hash(rawToken));
    }

    @Scheduled(cron = "0 20 3 * * *", zone = "UTC")
    @Transactional
    public void purgeExpiredFamilies() {
        jdbc.query("SELECT pg_advisory_xact_lock(782304991)",
                statement -> {},
                (org.springframework.jdbc.core.ResultSetExtractor<Boolean>) resultSet -> resultSet.next());
        jdbc.update("DELETE FROM auth_refresh_tokens WHERE family_expires_at < NOW() - INTERVAL '7 days'");
    }

    public String readCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) if (cookieName.equals(cookie.getName())) return cookie.getValue();
        return null;
    }

    public ResponseCookie cookie(SessionTokens session) {
        long seconds = Math.max(0, Duration.between(Instant.now(), session.refreshExpiresAt()).getSeconds());
        return ResponseCookie.from(cookieName, session.refreshToken())
                .httpOnly(true).secure(cookieSecure).sameSite(cookieSameSite).path("/api")
                .maxAge(Duration.ofSeconds(seconds)).build();
    }

    public ResponseCookie clearCookie() {
        return ResponseCookie.from(cookieName, "")
                .httpOnly(true).secure(cookieSecure).sameSite(cookieSameSite).path("/api")
                .maxAge(Duration.ZERO).build();
    }

    public void enforceOrigin(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        if (origin == null || origin.isBlank()) return;
        String referer = request.getHeader("Referer");
        try {
            java.net.URI originUri = java.net.URI.create(origin);
            java.net.URI refererUri = referer == null ? null : java.net.URI.create(referer);
            boolean matches = refererUri != null && originUri.getScheme().equalsIgnoreCase(refererUri.getScheme())
                    && originUri.getHost().equalsIgnoreCase(refererUri.getHost())
                    && effectivePort(originUri) == effectivePort(refererUri);
            if (!matches) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Origin check failed");
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Origin check failed");
        }
    }

    private static int effectivePort(java.net.URI uri) {
        if (uri.getPort() >= 0) return uri.getPort();
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private void revokeFamily(UUID familyId, Instant at) {
        jdbc.update("UPDATE auth_refresh_tokens SET revoked_at = ? WHERE family_id = ? AND revoked_at IS NULL",
                Timestamp.from(at), familyId);
    }

    private static Instant min(Instant left, Instant right) { return left.isBefore(right) ? left : right; }

    private static String newRefreshToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh session is invalid or expired");
    }

    record TokenRecord(UUID id, UUID familyId, UUID accountId, String workspaceId, int credentialVersion,
                       Instant expiresAt, Instant familyExpiresAt, Instant usedAt, Instant revokedAt) {}

    public record SessionTokens(String accessToken, String refreshToken, Instant expiresAt,
                                Instant refreshExpiresAt,
                                Account account, Membership membership, List<Membership> memberships) {}
}
