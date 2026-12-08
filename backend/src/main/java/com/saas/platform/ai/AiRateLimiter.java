package com.saas.platform.ai;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import java.util.List;

@Service
public class AiRateLimiter {
    private static final DefaultRedisScript<Long> INCREMENT_WITH_TTL = new DefaultRedisScript<>(
        "local current = redis.call('INCR', KEYS[1]); " +
            "if current == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]); end; " +
            "return current;", Long.class);
    private static final Map<String, Long> DAILY_LIMITS = Map.of(
        "STARTER", 100L,
        "PRO", 1_000L,
        "ENTERPRISE", 10_000L
    );

    private final StringRedisTemplate redisTemplate;

    public AiRateLimiter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void checkAndConsume(String tenantId, String plan) {
        long limit = DAILY_LIMITS.getOrDefault(plan == null ? "STARTER" : plan.toUpperCase(), 100L);
        String key = "rate-limit:ai:" + tenantId + ":" + LocalDate.now();
        Long used = redisTemplate.execute(INCREMENT_WITH_TTL, List.of(key),
            Long.toString(Duration.ofDays(1).toMillis()));
        if (used != null && used > limit) {
            throw new IllegalStateException("AI rate limit exceeded for plan " + plan);
        }
    }
}
