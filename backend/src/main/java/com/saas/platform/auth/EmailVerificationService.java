package com.saas.platform.auth;

import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.net.URI;
import java.net.URLEncoder;

@Service
public class EmailVerificationService {
    private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final long TOKEN_LIFETIME_SECONDS = 24 * 60 * 60;

    private final AccountRepository accountRepository;
    private final JdbcTemplate jdbcTemplate;
    private final JavaMailSender mailSender;
    private final String frontendUrl;
    private final String mailFrom;
    private final String companyName;

    public EmailVerificationService(AccountRepository accountRepository, JdbcTemplate jdbcTemplate,
                                    JavaMailSender mailSender,
                                    @Value("${app.frontend-url}") String frontendUrl,
                                    @Value("${app.mail.from}") String mailFrom,
                                    @Value("${app.company-name}") String companyName) {
        this.accountRepository = accountRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.mailSender = mailSender;
        this.frontendUrl = frontendUrl;
        this.mailFrom = mailFrom;
        this.companyName = companyName;
    }

    /** Issue a single active, expiring token for a new account and deliver its verification link. */
    @Transactional
    public void sendVerification(Account account, String redirect) {
        // This workflow may run before Hibernate's commit-time flush. The token row
        // has an FK to accounts, so persist pending JPA changes before JDBC writes.
        accountRepository.flush();
        String rawToken = newToken();
        Instant now = Instant.now();
        jdbcTemplate.update("UPDATE account_email_verification_tokens SET used_at = ? WHERE account_id = ? AND used_at IS NULL",
                Timestamp.from(now), account.getId());
        jdbcTemplate.update("INSERT INTO account_email_verification_tokens (account_id, token_hash, expires_at) VALUES (?, ?, ?)",
                account.getId(), hash(rawToken), Timestamp.from(now.plusSeconds(TOKEN_LIFETIME_SECONDS)));

        String redirectQuery = safeLocalRedirect(redirect)
                .map(value -> "?redirect=" + URLEncoder.encode(value, StandardCharsets.UTF_8))
                .orElse("");
        String url = frontendUrl.replaceAll("/+$", "") + "/verify-email" + redirectQuery + "#token=" + rawToken;
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(account.getEmail());
        message.setFrom(mailFrom);
        message.setSubject(companyName + " email verification");
        message.setText("Verify your email address within 24 hours using this link:\n\n" + url
                + "\n\nIf you did not create this account, you can ignore this email.");
        Runnable deliver = () -> {
            try {
                mailSender.send(message);
            } catch (MailException exception) {
                // Never log the verification link. The resend endpoint can recover delivery.
                log.error("Verification email delivery failed accountId={}", account.getId(), exception);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deliver.run();
                }
            });
        } else {
            deliver.run();
        }
    }

    /**
     * Resend is enumeration-safe and limited to one message per account in a five-minute
     * window. The check uses the database so it applies consistently across replicas.
     */
    @Transactional
    public void requestResend(String email) {
        accountRepository.findWithLockByEmailIgnoreCase(email.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(account -> !account.isEmailVerified())
                .filter(account -> !hasRecentVerificationMessage(account.getId()))
                .ifPresent(account -> sendVerification(account, null));
    }

    private boolean hasRecentVerificationMessage(UUID accountId) {
        Boolean recentlySent = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM account_email_verification_tokens " +
                        "WHERE account_id = ? AND used_at IS NULL AND created_at > NOW() - INTERVAL '5 minutes')",
                Boolean.class, accountId);
        return Boolean.TRUE.equals(recentlySent);
    }

    /**
     * Verifies a self-signup token. Empty means the token belongs to another verification
     * flow (currently workspace invitations), which the controller can delegate to.
     */
    @Transactional
    public Optional<String> verifySelfSignupToken(String rawToken) {
        String tokenHash = hash(rawToken);
        UUID accountId = jdbcTemplate.query(
                "SELECT account_id FROM account_email_verification_tokens WHERE token_hash = ?",
                statement -> statement.setString(1, tokenHash),
                resultSet -> resultSet.next() ? resultSet.getObject("account_id", UUID.class) : null);
        if (accountId == null) return Optional.empty();

        jdbcTemplate.query("SELECT id FROM accounts WHERE id = ? FOR UPDATE",
                statement -> statement.setObject(1, accountId),
                (ResultSetExtractor<Boolean>) resultSet -> resultSet.next());
        UUID tokenId = jdbcTemplate.query(
                "SELECT id FROM account_email_verification_tokens WHERE token_hash = ? AND account_id = ? AND used_at IS NULL AND expires_at > ? FOR UPDATE",
                statement -> {
                    statement.setString(1, tokenHash);
                    statement.setObject(2, accountId);
                    statement.setTimestamp(3, Timestamp.from(Instant.now()));
                },
                resultSet -> resultSet.next() ? resultSet.getObject("id", UUID.class) : null);
        if (tokenId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid, expired, or already used verification link");
        }

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid verification link"));
        account.setEmailVerified(true);
        accountRepository.flush();
        jdbcTemplate.update("UPDATE users SET email_verified = TRUE WHERE id IN " +
                "(SELECT user_id FROM memberships WHERE account_id = ?)", accountId);
        jdbcTemplate.update("UPDATE account_email_verification_tokens SET used_at = ? WHERE account_id = ? AND used_at IS NULL",
                Timestamp.from(Instant.now()), accountId);
        return Optional.of(account.getEmail());
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static Optional<String> safeLocalRedirect(String redirect) {
        if (redirect == null || !redirect.startsWith("/")) return Optional.empty();
        try {
            URI uri = URI.create(redirect);
            if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getRawPath() == null
                    || !uri.getRawPath().startsWith("/")) return Optional.empty();
            return Optional.of(uri.toASCIIString());
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
