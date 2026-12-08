package com.saas.platform.auth;

import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.sql.Timestamp;

@Service
public class PasswordResetService {
    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final long TOKEN_LIFETIME_SECONDS = 30 * 60;

    private final AccountRepository accountRepository;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final JavaMailSender mailSender;
    private final String frontendUrl;
    private final String mailFrom;
    private final String companyName;

    public PasswordResetService(AccountRepository accountRepository,
                                JdbcTemplate jdbcTemplate,
                                PasswordEncoder passwordEncoder,
                                JavaMailSender mailSender,
                                @Value("${app.frontend-url}") String frontendUrl,
                                @Value("${app.mail.from}") String mailFrom,
                                @Value("${app.company-name}") String companyName) {
        this.accountRepository = accountRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.frontendUrl = frontendUrl;
        this.mailFrom = mailFrom;
        this.companyName = companyName;
    }

    /** Returns normally for unknown addresses so the HTTP response cannot enumerate accounts. */
    @Transactional
    public void requestReset(String email) {
        accountRepository.findByEmailIgnoreCase(email.trim().toLowerCase(Locale.ROOT))
                .ifPresent(this::createAndSendToken);
    }

    private void createAndSendToken(Account account) {
        String rawToken = newToken();
        String tokenHash = hash(rawToken);
        Instant now = Instant.now();
        jdbcTemplate.update(
                "UPDATE password_reset_tokens SET used_at = ? WHERE account_id = ? AND used_at IS NULL",
                Timestamp.from(now), account.getId());
        jdbcTemplate.update(
                "INSERT INTO password_reset_tokens (account_id, token_hash, expires_at) VALUES (?, ?, ?)",
                account.getId(), tokenHash, Timestamp.from(now.plusSeconds(TOKEN_LIFETIME_SECONDS)));

        // Keep the credential in the fragment so it is not included in HTTP requests,
        // proxy logs, or referrer headers while the SPA loads.
        String resetUrl = frontendUrl.replaceAll("/+$", "") + "/reset-password#token=" + rawToken;
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(account.getEmail());
        message.setFrom(mailFrom);
        message.setSubject(companyName + " password reset");
        message.setText("A password reset was requested for this account. Use the link below within 30 minutes.\n\n"
                + resetUrl + "\n\nIf you did not request this, you can ignore this email.");
        try {
            mailSender.send(message);
        } catch (MailException exception) {
            // Never log the message or reset URL. Keep the caller response identical for all addresses.
            log.error("Password reset email delivery failed accountId={}", account.getId(), exception);
        }
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        String tokenHash = hash(rawToken);
        UUID accountId = jdbcTemplate.query(
                "SELECT account_id FROM password_reset_tokens WHERE token_hash = ? AND used_at IS NULL AND expires_at > ?",
                statement -> {
                    statement.setString(1, tokenHash);
                    statement.setTimestamp(2, Timestamp.from(Instant.now()));
                },
                resultSet -> resultSet.next()
                        ? resultSet.getObject("account_id", UUID.class)
                        : null);
        if (accountId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired password reset link");
        }

        // Lock the account before its token rows. Requests and redemptions use the same lock
        // order so concurrent resets cannot both win or deadlock while consuming sibling tokens.
        jdbcTemplate.query(
                "SELECT id FROM accounts WHERE id = ? FOR UPDATE",
                statement -> statement.setObject(1, accountId),
                resultSet -> {
                    return resultSet.next();
                });
        UUID tokenId = jdbcTemplate.query(
                "SELECT id FROM password_reset_tokens WHERE token_hash = ? AND account_id = ? AND used_at IS NULL AND expires_at > ? FOR UPDATE",
                statement -> {
                    statement.setString(1, tokenHash);
                    statement.setObject(2, accountId);
                    statement.setTimestamp(3, Timestamp.from(Instant.now()));
                },
                resultSet -> resultSet.next() ? resultSet.getObject("id", UUID.class) : null);
        if (tokenId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired password reset link");
        }

        String passwordHash = passwordEncoder.encode(newPassword);
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired password reset link"));
        account.setPasswordHash(passwordHash);
        account.setCredentialVersion(account.getCredentialVersion() + 1);
        accountRepository.flush();
        jdbcTemplate.update(
                "UPDATE users SET password_hash = ? WHERE id IN (SELECT user_id FROM memberships WHERE account_id = ?)",
                passwordHash, accountId);
        jdbcTemplate.update(
                "UPDATE password_reset_tokens SET used_at = ? WHERE account_id = ? AND used_at IS NULL",
                Timestamp.from(Instant.now()), accountId);
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

}
