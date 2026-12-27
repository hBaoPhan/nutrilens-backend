package com.nutrilens.recommendation.event;

import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.event.FoodCatalogChangedEvent;
import com.nutrilens.common.event.KafkaTopics;
import com.nutrilens.common.event.MealLoggedEvent;
import com.nutrilens.common.event.UserProfileUpdatedEvent;
import com.nutrilens.common.event.WaterUpdatedEvent;
import com.nutrilens.recommendation.store.RecommendationReadModelStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "nutrilens.kafka.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class RecommendationEventConsumer {

    private final RecommendationReadModelStore readModelStore;

    @KafkaListener(topics = KafkaTopics.MEAL_LOGGED, groupId = "${spring.kafka.consumer.group-id:recommendation-service-group}")
    public void handleMealLogged(MealLoggedEvent event) {
        if (event == null || event.getUsername() == null) {
            return;
        }
        if (!readModelStore.markEventProcessedIfNew(event.getEventId())) {
            log.debug("[REC CONSUMER] Skipping duplicate MealLoggedEvent id={}", event.getEventId());
            return;
        }
        readModelStore.saveTodayCalories(event.getUsername(), event.getLogDate(), event.getTodayTotalKcal());
        readModelStore.saveTodayMacros(
                event.getUsername(),
                event.getLogDate(),
                event.getTodayTotalProteinG(),
                event.getTodayTotalCarbG(),
                event.getTodayTotalFatG()
        );
        if ("CREATED".equalsIgnoreCase(event.getAction()) && event.getFoodCodes() != null && !event.getFoodCodes().isEmpty()) {
            readModelStore.recordRecentFoodCodes(event.getUsername(), event.getFoodCodes());
        }
        if ("CREATED".equalsIgnoreCase(event.getAction()) && event.getFoodNames() != null && !event.getFoodNames().isEmpty()) {
            readModelStore.recordRecentMealNames(event.getUsername(), event.getFoodNames());
        }
        readModelStore.evictUserRecommendationCache(event.getUsername());
        log.info("[REC CONSUMER] Synced meal event action={} user='{}' todayKcal={}",
                event.getAction(), event.getUsername(), event.getTodayTotalKcal());
    }

    @KafkaListener(topics = KafkaTopics.WATER_UPDATED, groupId = "${spring.kafka.consumer.group-id:recommendation-service-group}")
    public void handleWaterUpdated(WaterUpdatedEvent event) {
        if (event == null || event.getUsername() == null) {
            return;
        }
        if (!readModelStore.markEventProcessedIfNew(event.getEventId())) {
            return;
        }
        readModelStore.saveTodayWaterMl(event.getUsername(), event.getLogDate(), event.getAmountMl());
        log.info("[REC CONSUMER] Synced water event user='{}' amountMl={}", event.getUsername(), event.getAmountMl());
    }

    @KafkaListener(topics = KafkaTopics.USER_PROFILE_UPDATED, groupId = "${spring.kafka.consumer.group-id:recommendation-service-group}")
    public void handleUserProfileUpdated(UserProfileUpdatedEvent event) {
        if (event == null || event.getUsername() == null) {
            return;
        }
        if (!readModelStore.markEventProcessedIfNew(event.getEventId())) {
            return;
        }
        UserSummaryDTO summary = UserSummaryDTO.builder()
                .id(event.getUserId())
                .username(event.getUsername())
                .email(event.getEmail())
                .fullName(event.getFullName())
                .role(event.getRole())
                .weightKg(event.getWeightKg() != null ? event.getWeightKg().doubleValue() : 65.0)
                .heightCm(event.getHeightCm() != null ? event.getHeightCm().doubleValue() : 170.0)
                .dailyCalorieGoal(event.getDailyCalorieGoal())
                .gender(event.getGender())
                .age(event.getAge())
                .activityLevel(event.getActivityLevel())
                .fitnessGoal(event.getFitnessGoal())
                .healthConditions(event.getHealthConditions() != null ? event.getHealthConditions() : "")
                .allergies(event.getAllergies() != null ? event.getAllergies() : "")
                .build();
        readModelStore.saveUserSummary(summary);
        readModelStore.evictUserRecommendationCache(event.getUsername());
        log.info("[REC CONSUMER] Synced profile event user='{}' goal={} kcalGoal={}",
                event.getUsername(), event.getFitnessGoal(), event.getDailyCalorieGoal());
    }

    @KafkaListener(topics = KafkaTopics.FOOD_CATALOG_CHANGED, groupId = "${spring.kafka.consumer.group-id:recommendation-service-group}")
    public void handleFoodCatalogChanged(FoodCatalogChangedEvent event) {
        if (event == null) {
            return;
        }
        if (!readModelStore.markEventProcessedIfNew(event.getEventId())) {
            return;
        }
        readModelStore.evictFoodCatalog();
        readModelStore.evictAllRecommendationCaches();
        log.info("[REC CONSUMER] Evicted food catalog read-model after action={} code='{}'",
                event.getAction(), event.getFoodCode());
    }
}
