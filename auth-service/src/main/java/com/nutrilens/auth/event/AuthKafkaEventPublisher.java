package com.nutrilens.auth.event;

import com.nutrilens.common.event.AuthAuditEvent;
import com.nutrilens.common.event.EmailNotificationEvent;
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

    /**
     * Dispatches transactional email notifications (e.g., PASSWORD_CHANGED) only AFTER DB commit.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEmailNotificationAfterCommit(EmailNotificationEvent event) {
        publishEmailNow(event);
    }

    /**
     * Immediately publishes an {@link EmailNotificationEvent} to {@link KafkaTopics#NOTIFICATION_EMAIL}.
     * Returns {@code true} if handed off to Kafka producer cleanly, {@code false} if caller should fall back.
     */
    public boolean publishEmailNow(EmailNotificationEvent event) {
        if (event == null || event.getRecipientEmail() == null || event.getRecipientEmail().isBlank()) {
            return false;
        }
        String key = event.getRecipientEmail().trim().toLowerCase();
        try {
            kafkaTemplate.send(KafkaTopics.NOTIFICATION_EMAIL, key, event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("[AUTH KAFKA] Failed to publish {} type={} eventId={}: {}",
                                    KafkaTopics.NOTIFICATION_EMAIL, event.getNotificationType(), event.getEventId(), ex.getMessage());
                        } else {
                            log.debug("[AUTH KAFKA] Published {} type={} eventId={}",
                                    KafkaTopics.NOTIFICATION_EMAIL, event.getNotificationType(), event.getEventId());
                        }
                    });
            return true;
        } catch (Exception ex) {
            log.warn("[AUTH KAFKA] Kafka broker unavailable while publishing email notification: {}", ex.getMessage());
            return false;
        }
    }

    /**
     * Immediately publishes an {@link AuthAuditEvent} to {@link KafkaTopics#AUTH_AUDIT_LOGGED}.
     * Intentionally bypasses AFTER_COMMIT so failed-login audit logs survive caller transaction rollbacks.
     */
    public boolean publishAuditEvent(AuthAuditEvent event) {
        if (event == null || event.getUsername() == null || event.getUsername().isBlank()) {
            return false;
        }
        String key = event.getUsername().trim().toLowerCase();
        try {
            kafkaTemplate.send(KafkaTopics.AUTH_AUDIT_LOGGED, key, event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("[AUTH KAFKA] Failed to publish {} eventType={} user='{}': {}",
                                    KafkaTopics.AUTH_AUDIT_LOGGED, event.getEventType(), key, ex.getMessage());
                        } else {
                            log.debug("[AUTH KAFKA] Published {} eventType={} eventId={} user='{}'",
                                    KafkaTopics.AUTH_AUDIT_LOGGED, event.getEventType(), event.getEventId(), key);
                        }
                    });
            return true;
        } catch (Exception ex) {
            log.warn("[AUTH KAFKA] Kafka broker unavailable while publishing audit event: {}", ex.getMessage());
            return false;
        }
    }
}
