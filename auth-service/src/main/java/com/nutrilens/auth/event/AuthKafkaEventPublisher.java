package com.nutrilens.auth.event;

import com.nutrilens.common.event.KafkaTopics;
import com.nutrilens.common.event.UserProfileUpdatedEvent;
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
public class AuthKafkaEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onUserProfileUpdated(UserProfileUpdatedEvent event) {
        if (event == null || event.getUsername() == null) {
            return;
        }
        try {
            kafkaTemplate.send(KafkaTopics.USER_PROFILE_UPDATED, event.getUsername(), event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("[AUTH KAFKA] Failed to publish {} for '{}': {}",
                                    KafkaTopics.USER_PROFILE_UPDATED, event.getUsername(), ex.getMessage());
                        } else {
                            log.debug("[AUTH KAFKA] Published {} eventId={} for '{}'",
                                    KafkaTopics.USER_PROFILE_UPDATED, event.getEventId(), event.getUsername());
                        }
                    });
        } catch (Exception ex) {
            log.warn("[AUTH KAFKA] Kafka broker unavailable while publishing profile event: {}", ex.getMessage());
        }
    }
}
