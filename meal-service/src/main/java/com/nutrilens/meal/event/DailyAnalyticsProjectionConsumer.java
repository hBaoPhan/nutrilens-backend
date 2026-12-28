package com.nutrilens.meal.event;

import com.nutrilens.common.event.KafkaTopics;
import com.nutrilens.common.event.MealLoggedEvent;
import com.nutrilens.meal.service.DailyAnalyticsProjectionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Independent Kafka consumer group that keeps {@code daily_meal_analytics_projection} synchronized
 * in real time whenever meals are CREATED, UPDATED, or DELETED.
 */
@Component
@ConditionalOnProperty(name = "nutrilens.kafka.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class DailyAnalyticsProjectionConsumer {

    private static final String CONSUMER_KEY = "daily-analytics-projection";
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final DailyAnalyticsProjectionService projectionService;
    private final MealKafkaIdempotencyStore idempotencyStore;

    @KafkaListener(
            topics = KafkaTopics.MEAL_LOGGED,
            groupId = "${nutrilens.meal.analytics-consumer-group:meal-analytics-projection-group}"
    )
    public void onMealLogged(MealLoggedEvent event) {
        if (event == null) {
            return;
        }
        if (!idempotencyStore.claimIfNew(CONSUMER_KEY, event.getEventId())) {
            log.debug("[ANALYTICS PROJECTION] Skipping duplicate eventId={}", event.getEventId());
            return;
        }

        try {
            LocalDate statDate = parseDateOrToday(event.getLogDate());
            projectionService.refreshSingleDay(statDate);
            log.debug("[ANALYTICS PROJECTION] Refreshed daily projection for {} (action={}, eventId={})",
                    statDate, event.getAction(), event.getEventId());
        } catch (RuntimeException ex) {
            idempotencyStore.releaseClaim(CONSUMER_KEY, event.getEventId());
            throw ex;
        }
    }

    private LocalDate parseDateOrToday(String rawDate) {
        if (rawDate != null && !rawDate.isBlank()) {
            try {
                return LocalDate.parse(rawDate.trim());
            } catch (Exception ignored) {
            }
        }
        return LocalDate.now(VN_ZONE);
    }
}
