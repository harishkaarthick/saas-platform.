package com.saas.platform.ai;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;

@Service
public class AiRateLimiter {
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
        Long used = redisTemplate.opsForValue().increment(key);
        if (used != null && used == 1L) {
            redisTemplate.expire(key, Duration.ofDays(1));
        }
        if (used != null && used > limit) {
            throw new IllegalStateException("AI rate limit exceeded for plan " + plan);
        }
    }
}
