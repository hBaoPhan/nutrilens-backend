package com.nutrilens.common.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Asynchronous transactional email dispatch event published to {@link KafkaTopics#NOTIFICATION_EMAIL}.
 * Security invariant: plaintext OTP codes are NEVER placed in this payload; REGISTER_OTP events
 * reference a short-lived Redis dispatch key ({@code ephemeralDispatchKey}) that is read and deleted
 * immediately upon Brevo delivery.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailNotificationEvent {

    public static final String TYPE_REGISTER_OTP = "REGISTER_OTP";
    public static final String TYPE_PASSWORD_CHANGED = "PASSWORD_CHANGED";
    public static final String TYPE_NEW_DEVICE_LOGIN = "NEW_DEVICE_LOGIN";
    public static final String TYPE_SESSION_REPLAY_ALERT = "SESSION_REPLAY_ALERT";
    public static final String TYPE_WEEKLY_NUTRITION_DIGEST = "WEEKLY_NUTRITION_DIGEST";

    @Builder.Default
    private String eventId = UUID.randomUUID().toString();

    @Builder.Default
    private int schemaVersion = 1;

    @Builder.Default
    private Instant occurredAt = Instant.now();

    private String notificationType;
    private String recipientEmail;
    private String recipientName;
    private String username;

    /**
     * Optional ephemeral Redis key used strictly for REGISTER_OTP so plaintext codes never enter Kafka.
     */
    private String ephemeralDispatchKey;

    /**
     * Non-sensitive display metadata (ipAddress, deviceName, platform, expiryMinutes, weekly stats, etc.).
     */
    private Map<String, String> templateData;

    /**
     * Optional expiration epoch millis (used to skip stale OTP emails if consumer lagged past TTL).
     */
    private Long expiresAtEpochMs;
}
