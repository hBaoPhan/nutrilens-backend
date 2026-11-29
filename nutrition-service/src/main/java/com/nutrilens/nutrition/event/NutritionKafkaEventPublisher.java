package com.nutrilens.nutrition.event;

import com.nutrilens.common.event.FoodCatalogChangedEvent;
import com.nutrilens.common.event.KafkaTopics;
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
public class NutritionKafkaEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFoodCatalogChanged(FoodCatalogChangedEvent event) {
        if (event == null || event.getFoodCode() == null) {
            return;
        }
        try {
            kafkaTemplate.send(KafkaTopics.FOOD_CATALOG_CHANGED, event.getFoodCode(), event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("[NUTRITION KAFKA] Failed to publish {} for '{}': {}",
                                    KafkaTopics.FOOD_CATALOG_CHANGED, event.getFoodCode(), ex.getMessage());
                        } else {
                            log.debug("[NUTRITION KAFKA] Published {} action={} code='{}'",
                                    KafkaTopics.FOOD_CATALOG_CHANGED, event.getAction(), event.getFoodCode());
                        }
                    });
        } catch (Exception ex) {
            log.warn("[NUTRITION KAFKA] Kafka broker unavailable while publishing catalog event: {}", ex.getMessage());
        }
    }
}
