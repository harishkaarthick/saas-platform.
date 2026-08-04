package com.saas.platform.redis;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class RedisIntegrationIT extends AbstractIntegrationTest {
    @Autowired StringRedisTemplate redisTemplate;

    @Test
    void supportsCacheWriteEvictionAndTtlAgainstRealRedis() {
        redisTemplate.opsForValue().set("cache:test", "value", Duration.ofMillis(500));
        assertThat(redisTemplate.opsForValue().get("cache:test")).isEqualTo("value");
        assertThat(redisTemplate.getExpire("cache:test")).isPositive();

        await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(redisTemplate.opsForValue().get("cache:test")).isNull());

        redisTemplate.opsForValue().set("cache:evict", "value");
        assertThat(redisTemplate.delete("cache:evict")).isTrue();
        assertThat(redisTemplate.opsForValue().get("cache:evict")).isNull();
    }
}
