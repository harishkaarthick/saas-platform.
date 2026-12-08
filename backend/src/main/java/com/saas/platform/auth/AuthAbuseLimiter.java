package com.saas.platform.auth;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/** Shared, privacy-preserving request limits for unauthenticated auth endpoints. */
@Service
public class AuthAbuseLimiter {
    private static final DefaultRedisScript<Long> INCREMENT_WITH_TTL = new DefaultRedisScript<>(
            "local current = redis.call('INCR', KEYS[1]); " +
                    "if current == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]); end; " +
                    "return current;", Long.class);

    private final StringRedisTemplate redis;

    public AuthAbuseLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void check(String action, String identity, long limit, Duration window) {
        String key = "rate-limit:auth:" + action + ":" + digest(identity);
        Long count;
        try {
            count = redis.execute(INCREMENT_WITH_TTL, List.of(key), Long.toString(window.toMillis()));
        } catch (DataAccessException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Authentication is temporarily unavailable", exception);
        }
        if (count == null) {
            // Redis failures must not silently disable protection on public auth endpoints.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Authentication is temporarily unavailable");
        }
        if (count > limit) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many requests. Please try again later.");
        }
    }

    private static String digest(String identity) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(identity.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
