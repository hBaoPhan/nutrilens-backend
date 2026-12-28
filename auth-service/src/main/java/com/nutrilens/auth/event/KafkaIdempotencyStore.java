package com.nutrilens.auth.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Redis-backed idempotency, cooldown dedup, and sliding-window counter store for auth-service
 * Kafka consumers, with a thread-safe in-memory fallback for standalone unit tests.
 */
@Component
@Slf4j
public class KafkaIdempotencyStore {

    private static final String PROCESSED_PREFIX = "nutrilens:auth:kafka:processed:";
    private static final String DEDUP_PREFIX = "nutrilens:auth:kafka:dedup:";
    private static final String COUNTER_PREFIX = "nutrilens:auth:kafka:counter:";
    private static final Duration DEFAULT_IDEMPOTENCY_TTL = Duration.ofHours(24);

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    private final Map<String, Long> fallbackKeys = new ConcurrentHashMap<>();
    private final Map<String, CounterEntry> fallbackCounters = new ConcurrentHashMap<>();

    /**
     * Atomically claims an eventId for a consumer group. Returns {@code true} if this event has NOT
     * been processed yet, or {@code false} if it is a duplicate redelivery.
     */
    public boolean claimIfNew(String consumerName, String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return true;
        }
        String key = PROCESSED_PREFIX + consumerName + ":" + eventId.trim();
        return setIfAbsentWithTtl(key, DEFAULT_IDEMPOTENCY_TTL);
    }

    /**
     * Releases an idempotency claim when a transient failure occurs so Kafka retry can reprocess it.
     */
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

    /**
     * Claims a deduplication window key (e.g., 1-hour new-device alert dedup).
     */
    public boolean claimDedupWindow(String dedupKey, Duration ttl) {
        if (dedupKey == null || dedupKey.isBlank()) {
            return true;
        }
        return setIfAbsentWithTtl(DEDUP_PREFIX + dedupKey, ttl);
    }

    /**
     * Increments a sliding-window counter (e.g., failed login brute-force detection).
     */
    public long incrementCounter(String counterKey, Duration window) {
        String key = COUNTER_PREFIX + counterKey;
        if (redisTemplate != null) {
            try {
                Long next = redisTemplate.opsForValue().increment(key);
                if (next != null && next == 1L) {
                    redisTemplate.expire(key, window);
                }
                return next != null ? next : 1L;
            } catch (Exception ex) {
                log.debug("[AUTH KAFKA STORE] Redis counter fallback for {}: {}", counterKey, ex.getMessage());
            }
        }
        long now = System.currentTimeMillis();
        long expiresAt = now + window.toMillis();
        CounterEntry updated = fallbackCounters.compute(key, (k, prev) -> {
            if (prev == null || prev.expiresAtMs() < now) {
                return new CounterEntry(1L, expiresAt);
            }
            return new CounterEntry(prev.count() + 1L, prev.expiresAtMs());
        });
        return updated.count();
    }

    private boolean setIfAbsentWithTtl(String key, Duration ttl) {
        if (redisTemplate != null) {
            try {
                Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, "1", ttl);
                return Boolean.TRUE.equals(acquired);
            } catch (Exception ex) {
                log.debug("[AUTH KAFKA STORE] Redis SETNX fallback for {}: {}", key, ex.getMessage());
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

    private record CounterEntry(long count, long expiresAtMs) {}
}
