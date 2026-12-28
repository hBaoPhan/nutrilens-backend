package com.nutrilens.meal.event;

import com.nutrilens.common.event.EmailNotificationEvent;
import com.nutrilens.common.event.KafkaTopics;
import com.nutrilens.common.event.MealLoggedEvent;
import com.nutrilens.common.event.WaterUpdatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@ConditionalOnProperty(name = "nutrilens.kafka.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class MealKafkaEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMealLogged(MealLoggedEvent event) {
        if (event == null || event.getUsername() == null) {
            return;
        }
        try {
            kafkaTemplate.send(KafkaTopics.MEAL_LOGGED, event.getUsername(), event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("[MEAL KAFKA] Failed to publish {} for '{}': {}",
                                    KafkaTopics.MEAL_LOGGED, event.getUsername(), ex.getMessage());
                        } else {
                            log.debug("[MEAL KAFKA] Published {} action={} eventId={} for '{}'",
                                    KafkaTopics.MEAL_LOGGED, event.getAction(), event.getEventId(), event.getUsername());
                        }
                    });
        } catch (Exception ex) {
            log.warn("[MEAL KAFKA] Kafka broker unavailable while publishing meal event: {}", ex.getMessage());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onWaterUpdated(WaterUpdatedEvent event) {
        if (event == null || event.getUsername() == null) {
            return;
        }
        try {
            kafkaTemplate.send(KafkaTopics.WATER_UPDATED, event.getUsername(), event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("[MEAL KAFKA] Failed to publish {} for '{}': {}",
                                    KafkaTopics.WATER_UPDATED, event.getUsername(), ex.getMessage());
                        } else {
                            log.debug("[MEAL KAFKA] Published {} eventId={} for '{}' ({} ml)",
                                    KafkaTopics.WATER_UPDATED, event.getEventId(), event.getUsername(), event.getAmountMl());
                        }
                    });
        } catch (Exception ex) {
            log.warn("[MEAL KAFKA] Kafka broker unavailable while publishing water event: {}", ex.getMessage());
        }
    }

    public boolean publishEmailNotification(EmailNotificationEvent event) {
        if (event == null || event.getRecipientEmail() == null || event.getRecipientEmail().isBlank()) {
            return false;
        }
        String key = event.getRecipientEmail().trim().toLowerCase();
        try {
            kafkaTemplate.send(KafkaTopics.NOTIFICATION_EMAIL, key, event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("[MEAL KAFKA] Failed to publish {} type={} eventId={}: {}",
                                    KafkaTopics.NOTIFICATION_EMAIL, event.getNotificationType(), event.getEventId(), ex.getMessage());
                        } else {
                            log.debug("[MEAL KAFKA] Published {} type={} eventId={}",
                                    KafkaTopics.NOTIFICATION_EMAIL, event.getNotificationType(), event.getEventId());
                        }
                    });
            return true;
        } catch (Exception ex) {
            log.warn("[MEAL KAFKA] Kafka broker unavailable while publishing email notification: {}", ex.getMessage());
            return false;
        }
    }
}
