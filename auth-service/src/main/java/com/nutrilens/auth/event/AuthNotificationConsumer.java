package com.nutrilens.auth.event;

import com.nutrilens.auth.service.BrevoEmailService;
import com.nutrilens.auth.service.RegistrationOtpService;
import com.nutrilens.common.event.EmailNotificationEvent;
import com.nutrilens.common.event.KafkaTopics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Consumes {@link KafkaTopics#NOTIFICATION_EMAIL} events and delivers transactional emails via Brevo API v3.
 * Guarantees idempotency by eventId (Redis SETNX) and zero plaintext OTP retention in Kafka.
 */
@Component
@ConditionalOnProperty(name = "nutrilens.kafka.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class AuthNotificationConsumer {

    private static final String CONSUMER_KEY = "email-notification";

    private final BrevoEmailService brevoEmailService;
    private final RegistrationOtpService registrationOtpService;
    private final KafkaIdempotencyStore idempotencyStore;

    @KafkaListener(
            topics = KafkaTopics.NOTIFICATION_EMAIL,
            groupId = "${nutrilens.auth.email-consumer-group:auth-notification-group}"
    )
    public void onEmailNotification(EmailNotificationEvent event) {
        if (event == null || event.getRecipientEmail() == null || event.getRecipientEmail().isBlank()) {
            log.warn("[AUTH EMAIL CONSUMER] Skipping malformed email event (null payload or recipient)");
            return;
        }
        if (!idempotencyStore.claimIfNew(CONSUMER_KEY, event.getEventId())) {
            log.debug("[AUTH EMAIL CONSUMER] Skipping duplicate eventId={}", event.getEventId());
            return;
        }

        String type = event.getNotificationType() != null ? event.getNotificationType().trim().toUpperCase() : "";
        try {
            switch (type) {
                case EmailNotificationEvent.TYPE_REGISTER_OTP -> handleRegistrationOtp(event);
                case EmailNotificationEvent.TYPE_PASSWORD_CHANGED,
                     EmailNotificationEvent.TYPE_NEW_DEVICE_LOGIN,
                     EmailNotificationEvent.TYPE_SESSION_REPLAY_ALERT ->
                        brevoEmailService.sendSecurityAlertEmail(
                                event.getRecipientEmail(),
                                event.getRecipientName(),
                                type,
                                event.getTemplateData()
                        );
                case EmailNotificationEvent.TYPE_WEEKLY_NUTRITION_DIGEST ->
                        brevoEmailService.sendWeeklyNutritionDigestEmail(
                                event.getRecipientEmail(),
                                event.getRecipientName(),
                                event.getTemplateData()
                        );
                default -> log.warn("[AUTH EMAIL CONSUMER] Unknown notificationType='{}' for eventId={}",
                        type, event.getEventId());
            }
        } catch (RuntimeException ex) {
            // Release idempotency claim so Kafka error handler can retry transient Brevo/network failures
            idempotencyStore.releaseClaim(CONSUMER_KEY, event.getEventId());
            throw ex;
        }
    }

    private void handleRegistrationOtp(EmailNotificationEvent event) {
        if (event.getExpiresAtEpochMs() != null && System.currentTimeMillis() > event.getExpiresAtEpochMs()) {
            log.warn("[AUTH EMAIL CONSUMER] Skipping expired OTP email eventId={}", event.getEventId());
            registrationOtpService.deleteEphemeralOtp(event.getEphemeralDispatchKey());
            return;
        }

        String otpCode = registrationOtpService.readEphemeralOtp(event.getEphemeralDispatchKey());
        if (otpCode == null || otpCode.isBlank()) {
            log.warn("[AUTH EMAIL CONSUMER] Ephemeral OTP already expired or consumed for eventId={}", event.getEventId());
            return;
        }

        int expiryMinutes = parseExpiryMinutes(event.getTemplateData());
        brevoEmailService.sendRegistrationOtpEmail(
                event.getRecipientEmail(),
                event.getRecipientName(),
                otpCode,
                expiryMinutes
        );
        // Delete ephemeral OTP only after successful delivery so transient retries still succeed
        registrationOtpService.deleteEphemeralOtp(event.getEphemeralDispatchKey());
    }

    private static int parseExpiryMinutes(Map<String, String> data) {
        if (data == null || !data.containsKey("expiryMinutes")) {
            return 5;
        }
        try {
            return Math.max(1, Integer.parseInt(data.get("expiryMinutes")));
        } catch (NumberFormatException ignored) {
            return 5;
        }
    }
}
