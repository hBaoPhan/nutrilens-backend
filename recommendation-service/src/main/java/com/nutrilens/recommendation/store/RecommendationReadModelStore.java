package com.nutrilens.recommendation.store;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.recommendation.dto.MealRecommendationResponseDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * CQRS Read Model backed by Redis for sub-millisecond recommendation reads,
 * anti-repeat meal history, and idempotent Kafka event processing.
 */
@Component
@Slf4j
public class RecommendationReadModelStore {

    private static final String KEY_USER_PREFIX = "rec:user:";
    private static final String KEY_KCAL_PREFIX = "rec:today-kcal:";
    private static final String KEY_MACROS_PREFIX = "rec:today-macros:";
    private static final String KEY_WATER_PREFIX = "rec:today-water:";
    private static final String KEY_RECENT_FOODS_PREFIX = "rec:recent-foods:";
    private static final String KEY_RECENT_NAMES_PREFIX = "rec:recent-names:";
    private static final String KEY_FOOD_CATALOG = "rec:foods-catalog";
    private static final String KEY_PROCESSED_EVENT_PREFIX = "rec:processed-event:";
    private static final String KEY_NEXT_MEAL_PREFIX = "rec:next-meal:";
    private static final String KEY_USER_CACHE_VER_PREFIX = "rec:next-meal-ver:user:";
    private static final String KEY_GLOBAL_CACHE_VER = "rec:next-meal-ver:global";
    public static final String KEY_SHARED_CATALOG_VERSION = "nutrilens:catalog:version";

    private static final int MAX_RECENT_FOODS = 5;
    private static final int MAX_RECENT_MEAL_NAMES = 8;

    public record TodayMacros(BigDecimal proteinG, BigDecimal carbG, BigDecimal fatG) {
        public static TodayMacros zero() {
            return new TodayMacros(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
    }

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RecommendationReadModelStore(
            @Autowired(required = false) StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Marks eventId as processed using Redis SETNX with 24h TTL.
     * Returns true if this is a brand-new event; false if already processed (duplicate).
     */
    public boolean markEventProcessedIfNew(String eventId) {
        if (eventId == null || eventId.isBlank() || redisTemplate == null) {
            return true;
        }
        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(
                    KEY_PROCESSED_EVENT_PREFIX + eventId.trim(),
                    "1",
                    Duration.ofHours(24)
            );
            return !Boolean.FALSE.equals(acquired);
        } catch (Exception ex) {
            log.warn("[REC STORE] Redis idempotency check failed, proceeding: {}", ex.getMessage());
            return true;
        }
    }

    public Optional<UserSummaryDTO> getUserSummary(String username) {
        if (redisTemplate == null || username == null || username.isBlank()) {
            return Optional.empty();
        }
        try {
            String json = redisTemplate.opsForValue().get(KEY_USER_PREFIX + username.trim().toLowerCase());
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, UserSummaryDTO.class));
        } catch (Exception ex) {
            log.debug("[REC STORE] User read-model miss/error for '{}': {}", username, ex.getMessage());
            return Optional.empty();
        }
    }

    public void saveUserSummary(UserSummaryDTO summary) {
        if (redisTemplate == null || summary == null || summary.getUsername() == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(summary);
            redisTemplate.opsForValue().set(
                    KEY_USER_PREFIX + summary.getUsername().trim().toLowerCase(),
                    json,
                    Duration.ofHours(6)
            );
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to cache user summary for '{}': {}", summary.getUsername(), ex.getMessage());
        }
    }

    public Optional<BigDecimal> getTodayCalories(String username, LocalDate date) {
        if (redisTemplate == null || username == null || date == null) {
            return Optional.empty();
        }
        try {
            String val = redisTemplate.opsForValue().get(kcalKey(username, date.toString()));
            if (val == null || val.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(new BigDecimal(val));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public void saveTodayCalories(String username, String logDate, BigDecimal totalKcal) {
        if (redisTemplate == null || username == null || logDate == null || totalKcal == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                    kcalKey(username, logDate),
                    totalKcal.toPlainString(),
                    Duration.ofHours(24)
            );
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to cache today calories for '{}': {}", username, ex.getMessage());
        }
    }

    public void saveTodayWaterMl(String username, String logDate, Integer amountMl) {
        if (redisTemplate == null || username == null || logDate == null || amountMl == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                    KEY_WATER_PREFIX + username.trim().toLowerCase() + ":" + logDate,
                    String.valueOf(amountMl),
                    Duration.ofHours(24)
            );
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to cache water intake for '{}': {}", username, ex.getMessage());
        }
    }

    public List<String> getRecentFoodCodes(String username) {
        if (redisTemplate == null || username == null || username.isBlank()) {
            return Collections.emptyList();
        }
        try {
            String json = redisTemplate.opsForValue().get(KEY_RECENT_FOODS_PREFIX + username.trim().toLowerCase());
            if (json == null || json.isBlank()) {
                return Collections.emptyList();
            }
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    public void recordRecentFoodCodes(String username, List<String> newFoodCodes) {
        if (redisTemplate == null || username == null || newFoodCodes == null || newFoodCodes.isEmpty()) {
            return;
        }
        try {
            Set<String> merged = new LinkedHashSet<>();
            for (String code : newFoodCodes) {
                if (code != null && !code.isBlank()) {
                    merged.add(code.trim().toUpperCase());
                }
            }
            for (String existing : getRecentFoodCodes(username)) {
                if (merged.size() >= MAX_RECENT_FOODS) {
                    break;
                }
                merged.add(existing);
            }
            List<String> bounded = new ArrayList<>(merged).subList(0, Math.min(merged.size(), MAX_RECENT_FOODS));
            redisTemplate.opsForValue().set(
                    KEY_RECENT_FOODS_PREFIX + username.trim().toLowerCase(),
                    objectMapper.writeValueAsString(bounded),
                    Duration.ofHours(24)
            );
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to record recent foods for '{}': {}", username, ex.getMessage());
        }
    }

    public Optional<List<FoodItemDTO>> getFoodCatalog() {
        if (redisTemplate == null) {
            return Optional.empty();
        }
        try {
            String json = redisTemplate.opsForValue().get(KEY_FOOD_CATALOG);
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, new TypeReference<List<FoodItemDTO>>() {}));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public void saveFoodCatalog(List<FoodItemDTO> foods) {
        if (redisTemplate == null || foods == null || foods.isEmpty()) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                    KEY_FOOD_CATALOG,
                    objectMapper.writeValueAsString(foods),
                    Duration.ofMinutes(30)
            );
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to cache food catalog: {}", ex.getMessage());
        }
    }

    public void evictFoodCatalog() {
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.delete(KEY_FOOD_CATALOG);
            redisTemplate.opsForValue().set(
                    KEY_SHARED_CATALOG_VERSION,
                    String.valueOf(System.currentTimeMillis()),
                    Duration.ofDays(7)
            );
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to evict food catalog cache: {}", ex.getMessage());
        }
    }

    public Optional<MealRecommendationResponseDTO> getCachedNextMealRecommendation(String username, String cacheSignature) {
        if (redisTemplate == null || username == null || cacheSignature == null) {
            return Optional.empty();
        }
        try {
            String json = redisTemplate.opsForValue().get(nextMealKey(username, cacheSignature));
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, MealRecommendationResponseDTO.class));
        } catch (Exception ex) {
            log.debug("[REC STORE] Next-meal cache miss/error for '{}': {}", username, ex.getMessage());
            return Optional.empty();
        }
    }

    public void saveCachedNextMealRecommendation(String username, String cacheSignature, MealRecommendationResponseDTO dto) {
        if (redisTemplate == null || username == null || cacheSignature == null || dto == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                    nextMealKey(username, cacheSignature),
                    objectMapper.writeValueAsString(dto),
                    Duration.ofMinutes(15)
            );
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to cache next-meal recommendation for '{}': {}", username, ex.getMessage());
        }
    }

    public Optional<TodayMacros> getTodayMacros(String username, LocalDate date) {
        if (redisTemplate == null || username == null || date == null) {
            return Optional.empty();
        }
        try {
            String json = redisTemplate.opsForValue().get(macrosKey(username, date.toString()));
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, TodayMacros.class));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public void saveTodayMacros(String username, String logDate, BigDecimal proteinG, BigDecimal carbG, BigDecimal fatG) {
        if (redisTemplate == null || username == null || logDate == null) {
            return;
        }
        if (proteinG == null && carbG == null && fatG == null) {
            return;
        }
        try {
            TodayMacros payload = new TodayMacros(
                    proteinG != null ? proteinG : BigDecimal.ZERO,
                    carbG != null ? carbG : BigDecimal.ZERO,
                    fatG != null ? fatG : BigDecimal.ZERO
            );
            redisTemplate.opsForValue().set(
                    macrosKey(username, logDate),
                    objectMapper.writeValueAsString(payload),
                    Duration.ofHours(24)
            );
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to cache today macros for '{}': {}", username, ex.getMessage());
        }
    }

    public List<String> getRecentMealNames(String username) {
        if (redisTemplate == null || username == null || username.isBlank()) {
            return Collections.emptyList();
        }
        try {
            String json = redisTemplate.opsForValue().get(KEY_RECENT_NAMES_PREFIX + username.trim().toLowerCase());
            if (json == null || json.isBlank()) {
                return Collections.emptyList();
            }
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    public void recordRecentMealNames(String username, List<String> newMealNames) {
        if (redisTemplate == null || username == null || newMealNames == null || newMealNames.isEmpty()) {
            return;
        }
        try {
            Set<String> merged = new LinkedHashSet<>();
            for (String name : newMealNames) {
                if (name != null && !name.isBlank()) {
                    merged.add(name.trim());
                }
            }
            for (String existing : getRecentMealNames(username)) {
                if (merged.size() >= MAX_RECENT_MEAL_NAMES) {
                    break;
                }
                merged.add(existing);
            }
            List<String> bounded = new ArrayList<>(merged).subList(0, Math.min(merged.size(), MAX_RECENT_MEAL_NAMES));
            redisTemplate.opsForValue().set(
                    KEY_RECENT_NAMES_PREFIX + username.trim().toLowerCase(),
                    objectMapper.writeValueAsString(bounded),
                    Duration.ofHours(24)
            );
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to record recent meal names for '{}': {}", username, ex.getMessage());
        }
    }

    public void evictUserRecommendationCache(String username) {
        if (redisTemplate == null || username == null || username.isBlank()) {
            return;
        }
        try {
            String verKey = KEY_USER_CACHE_VER_PREFIX + username.trim().toLowerCase();
            redisTemplate.opsForValue().increment(verKey);
            redisTemplate.expire(verKey, Duration.ofDays(7));
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to bump next-meal cache version for '{}': {}", username, ex.getMessage());
        }
    }

    public void evictAllRecommendationCaches() {
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().increment(KEY_GLOBAL_CACHE_VER);
            redisTemplate.expire(KEY_GLOBAL_CACHE_VER, Duration.ofDays(30));
        } catch (Exception ex) {
            log.warn("[REC STORE] Failed to bump global next-meal cache version: {}", ex.getMessage());
        }
    }

    private String nextMealKey(String username, String cacheSignature) {
        String normUser = username.trim().toLowerCase();
        String globalVer = readVersionToken(KEY_GLOBAL_CACHE_VER);
        String userVer = readVersionToken(KEY_USER_CACHE_VER_PREFIX + normUser);
        return KEY_NEXT_MEAL_PREFIX + normUser + ":g" + globalVer + ":u" + userVer + ":" + cacheSignature;
    }

    private String readVersionToken(String key) {
        if (redisTemplate == null) {
            return "0";
        }
        try {
            String val = redisTemplate.opsForValue().get(key);
            return (val == null || val.isBlank()) ? "0" : val.trim();
        } catch (Exception ex) {
            return "0";
        }
    }

    private String macrosKey(String username, String logDate) {
        return KEY_MACROS_PREFIX + username.trim().toLowerCase() + ":" + logDate;
    }

    private String kcalKey(String username, String logDate) {
        return KEY_KCAL_PREFIX + username.trim().toLowerCase() + ":" + logDate;
    }
}
