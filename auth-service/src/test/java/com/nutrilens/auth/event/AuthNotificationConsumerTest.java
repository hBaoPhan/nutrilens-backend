package com.nutrilens.auth.event;

import com.nutrilens.auth.service.BrevoEmailService;
import com.nutrilens.auth.service.RegistrationOtpService;
import com.nutrilens.common.event.EmailNotificationEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthNotificationConsumerTest {

    @Mock
    private BrevoEmailService brevoEmailService;
    @Mock
    private RegistrationOtpService registrationOtpService;

    private KafkaIdempotencyStore idempotencyStore;
    private AuthNotificationConsumer consumer;

    @BeforeEach
    void setUp() {
        idempotencyStore = new KafkaIdempotencyStore();
        consumer = new AuthNotificationConsumer(brevoEmailService, registrationOtpService, idempotencyStore);
    }

    @Test
    void onEmailNotification_registerOtp_readsDeletesEphemeralOtpAndEnforcesIdempotency() {
        when(registrationOtpService.readEphemeralOtp("dispatch-123")).thenReturn("482910");

        EmailNotificationEvent event = EmailNotificationEvent.builder()
                .eventId("evt-otp-1")
                .notificationType(EmailNotificationEvent.TYPE_REGISTER_OTP)
                .recipientEmail("user@example.com")
                .recipientName("An Nguyen")
                .ephemeralDispatchKey("dispatch-123")
                .templateData(Map.of("expiryMinutes", "5"))
                .expiresAtEpochMs(System.currentTimeMillis() + 60_000L)
                .build();

        consumer.onEmailNotification(event);
        // Duplicate redelivery must be ignored by idempotency store
        consumer.onEmailNotification(event);

        verify(brevoEmailService, times(1))
                .sendRegistrationOtpEmail("user@example.com", "An Nguyen", "482910", 5);
        verify(registrationOtpService, times(1)).deleteEphemeralOtp("dispatch-123");
    }

    @Test
    void onEmailNotification_expiredOtp_skipsDeliveryAndCleansSlot() {
        EmailNotificationEvent expired = EmailNotificationEvent.builder()
                .eventId("evt-otp-expired")
                .notificationType(EmailNotificationEvent.TYPE_REGISTER_OTP)
                .recipientEmail("user@example.com")
                .recipientName("An Nguyen")
                .ephemeralDispatchKey("dispatch-old")
                .expiresAtEpochMs(System.currentTimeMillis() - 10_000L)
                .build();

        consumer.onEmailNotification(expired);

        verify(brevoEmailService, never()).sendRegistrationOtpEmail(any(), any(), any(), anyInt());
        verify(registrationOtpService, times(1)).deleteEphemeralOtp("dispatch-old");
    }

    @Test
    void onEmailNotification_transientFailureReleasesIdempotencyClaimForRetry() {
        when(registrationOtpService.readEphemeralOtp("dispatch-retry")).thenReturn("123456");
        doThrow(new IllegalStateException("Brevo 503"))
                .doNothing()
                .when(brevoEmailService)
                .sendRegistrationOtpEmail("retry@example.com", "Retry User", "123456", 5);

        EmailNotificationEvent event = EmailNotificationEvent.builder()
                .eventId("evt-retry-1")
                .notificationType(EmailNotificationEvent.TYPE_REGISTER_OTP)
                .recipientEmail("retry@example.com")
                .recipientName("Retry User")
                .ephemeralDispatchKey("dispatch-retry")
                .templateData(Map.of("expiryMinutes", "5"))
                .expiresAtEpochMs(System.currentTimeMillis() + 60_000L)
                .build();

        assertThrows(IllegalStateException.class, () -> consumer.onEmailNotification(event));
        // Retry must succeed and delete ephemeral OTP only after delivery succeeds
        consumer.onEmailNotification(event);

        verify(brevoEmailService, times(2))
                .sendRegistrationOtpEmail("retry@example.com", "Retry User", "123456", 5);
        verify(registrationOtpService, times(1)).deleteEphemeralOtp("dispatch-retry");
    }

    @Test
    void onEmailNotification_dispatchesSecurityAndWeeklyDigestTemplates() {
        EmailNotificationEvent pwdEvent = EmailNotificationEvent.builder()
                .eventId("evt-pwd-1")
                .notificationType(EmailNotificationEvent.TYPE_PASSWORD_CHANGED)
                .recipientEmail("sec@example.com")
                .recipientName("Sec User")
                .templateData(Map.of("deviceName", "iPhone 16", "ipAddress", "1.2.3.4"))
                .build();

        EmailNotificationEvent digestEvent = EmailNotificationEvent.builder()
                .eventId("evt-digest-1")
                .notificationType(EmailNotificationEvent.TYPE_WEEKLY_NUTRITION_DIGEST)
                .recipientEmail("digest@example.com")
                .recipientName("Digest User")
                .templateData(Map.of("mealCount", "14", "avgDailyKcal", "1850"))
                .build();

        consumer.onEmailNotification(pwdEvent);
        consumer.onEmailNotification(digestEvent);

        verify(brevoEmailService, times(1))
                .sendSecurityAlertEmail(eq("sec@example.com"), eq("Sec User"),
                        eq(EmailNotificationEvent.TYPE_PASSWORD_CHANGED), anyMap());
        verify(brevoEmailService, times(1))
                .sendWeeklyNutritionDigestEmail(eq("digest@example.com"), eq("Digest User"), anyMap());
    }
}
