package com.nutrilens.common.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Asynchronous authentication & security audit trail event published to {@link KafkaTopics#AUTH_AUDIT_LOGGED}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthAuditEvent {

    @Builder.Default
    private String eventId = UUID.randomUUID().toString();

    @Builder.Default
    private int schemaVersion = 1;

    @Builder.Default
    private Instant occurredAt = Instant.now();

    private Long userId;
    private String username;
    private String eventType;
    private String ipAddress;
    private String deviceName;
    private String platform;
    private String userAgent;
    private String failureReason;
    private LocalDateTime loggedAt;
}
