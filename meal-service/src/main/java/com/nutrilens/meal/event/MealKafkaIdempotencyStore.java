package com.nutrilens.meal.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Redis-backed idempotency and notification deduplication store for meal-service Kafka consumers,
 * with a thread-safe in-memory fallback for standalone unit tests.
 */
@Component
@Slf4j
public class MealKafkaIdempotencyStore {

    private static final String PROCESSED_PREFIX = "nutrilens:meal:kafka:processed:";
    private static final String DEDUP_PREFIX = "nutrilens:meal:notif:dedup:";
    private static final Duration DEFAULT_IDEMPOTENCY_TTL = Duration.ofHours(24);

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    private final Map<String, Long> fallbackKeys = new ConcurrentHashMap<>();

    public boolean claimIfNew(String consumerName, String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return true;
        }
        String key = PROCESSED_PREFIX + consumerName + ":" + eventId.trim();
        return setIfAbsentWithTtl(key, DEFAULT_IDEMPOTENCY_TTL);
    }

    public void releaseClaim(String consumerName, String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return;
        }
        String key = PROCESSED_PREFIX + consumerName + ":" + eventId.trim();
        fallbackKeys.remove(key);
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(key);
            } catch (Exception ignored) {
            }
        }
    }

    public boolean claimDedupWindow(String dedupKey, Duration ttl) {
        if (dedupKey == null || dedupKey.isBlank()) {
            return true;
        }
        return setIfAbsentWithTtl(DEDUP_PREFIX + dedupKey, ttl);
    }

    private boolean setIfAbsentWithTtl(String key, Duration ttl) {
        if (redisTemplate != null) {
            try {
                Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, "1", ttl);
                return Boolean.TRUE.equals(acquired);
            } catch (Exception ex) {
                log.debug("[MEAL KAFKA STORE] Redis SETNX fallback for {}: {}", key, ex.getMessage());
            }
        }
        long now = System.currentTimeMillis();
        long expiresAt = now + ttl.toMillis();
        Long prev = fallbackKeys.get(key);
        if (prev != null && prev >= now) {
            return false;
        }
        fallbackKeys.put(key, expiresAt);
        return true;
    }
}
