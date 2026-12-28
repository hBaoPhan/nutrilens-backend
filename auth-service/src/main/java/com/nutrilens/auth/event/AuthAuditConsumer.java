package com.nutrilens.auth.event;

import com.nutrilens.auth.entity.User;
import com.nutrilens.auth.repository.LoginAuditLogRepository;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.auth.service.impl.LoginAuditService;
import com.nutrilens.common.event.AuthAuditEvent;
import com.nutrilens.common.event.EmailNotificationEvent;
import com.nutrilens.common.event.KafkaTopics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * Consumes {@link KafkaTopics#AUTH_AUDIT_LOGGED} events asynchronously:
 * 1. Checks idempotency via Redis.
 * 2. Detects logins from previously unseen devices/platforms and dispatches a NEW_DEVICE_LOGIN email alert.
 * 3. Detects brute-force login failure spikes in a sliding window and emits structured security anomaly alerts.
 * 4. Persists durable audit trails into {@code login_audit_logs}.
 */
@Component
@ConditionalOnProperty(name = "nutrilens.kafka.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class AuthAuditConsumer {

    private static final String CONSUMER_KEY = "auth-audit";
    private static final List<String> SUCCESS_LOGIN_EVENTS = List.of(
            "LOGIN_SUCCESS", "GOOGLE_LOGIN_SUCCESS", "REGISTER_SUCCESS", "REGISTER_OTP_SUCCESS", "GOOGLE_REGISTER_SUCCESS"
    );
    private static final DateTimeFormatter DISPLAY_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final LoginAuditService loginAuditService;
    private final LoginAuditLogRepository loginAuditLogRepository;
    private final UserRepository userRepository;
    private final KafkaIdempotencyStore idempotencyStore;

    @Autowired(required = false)
    private AuthKafkaEventPublisher authKafkaEventPublisher;

    @Value("${nutrilens.auth.security-email-alerts-enabled:true}")
    private boolean securityEmailAlertsEnabled = true;

    @Value("${nutrilens.auth.brute-force-window-seconds:300}")
    private int bruteForceWindowSeconds = 300;

    @Value("${nutrilens.auth.brute-force-threshold:5}")
    private int bruteForceThreshold = 5;

    public void setAuthKafkaEventPublisher(AuthKafkaEventPublisher authKafkaEventPublisher) {
        this.authKafkaEventPublisher = authKafkaEventPublisher;
    }

    public void setSecurityEmailAlertsEnabled(boolean securityEmailAlertsEnabled) {
        this.securityEmailAlertsEnabled = securityEmailAlertsEnabled;
    }

    @KafkaListener(
            topics = KafkaTopics.AUTH_AUDIT_LOGGED,
            groupId = "${nutrilens.auth.audit-consumer-group:auth-audit-group}"
    )
    public void onAuthAuditEvent(AuthAuditEvent event) {
        if (event == null || event.getEventType() == null) {
            return;
        }
        if (!idempotencyStore.claimIfNew(CONSUMER_KEY, event.getEventId())) {
            log.debug("[AUTH AUDIT CONSUMER] Skipping duplicate eventId={}", event.getEventId());
            return;
        }

        try {
            // 1. Evaluate new-device login BEFORE persisting current login row
            if (securityEmailAlertsEnabled && isLoginSuccessEvent(event.getEventType()) && event.getUserId() != null) {
                detectAndAlertNewDevice(event);
            }

            // 2. Evaluate brute-force anomaly window on failed login attempts
            if ("LOGIN_FAILED".equalsIgnoreCase(event.getEventType())) {
                detectBruteForceSpike(event);
            }

            // 3. Persist audit log into MySQL
            loginAuditService.persistAuditEvent(event);
        } catch (RuntimeException ex) {
            idempotencyStore.releaseClaim(CONSUMER_KEY, event.getEventId());
            throw ex;
        }
    }

    private boolean isLoginSuccessEvent(String eventType) {
        return "LOGIN_SUCCESS".equalsIgnoreCase(eventType) || "GOOGLE_LOGIN_SUCCESS".equalsIgnoreCase(eventType);
    }

    private void detectAndAlertNewDevice(AuthAuditEvent event) {
        if (authKafkaEventPublisher == null) {
            return;
        }
        String device = event.getDeviceName() != null ? event.getDeviceName() : "Unknown Device";
        String platform = event.getPlatform() != null ? event.getPlatform() : "UNKNOWN";

        boolean hasPriorHistory = loginAuditLogRepository.existsByUserIdAndEventTypeIn(
                event.getUserId(), SUCCESS_LOGIN_EVENTS);
        if (!hasPriorHistory) {
            return;
        }

        boolean knownDevice = loginAuditLogRepository.existsByUserIdAndDeviceNameAndPlatformAndEventTypeIn(
                event.getUserId(), device, platform, SUCCESS_LOGIN_EVENTS);
        if (knownDevice) {
            return;
        }

        String dedupKey = "new-device:" + event.getUserId() + ":" + platform + ":" + device;
        if (!idempotencyStore.claimDedupWindow(dedupKey, Duration.ofHours(1))) {
            return;
        }

        User user = userRepository.findById(event.getUserId()).orElse(null);
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            return;
        }

        LocalDateTime time = event.getLoggedAt() != null ? event.getLoggedAt() : LocalDateTime.now();
        EmailNotificationEvent alert = EmailNotificationEvent.builder()
                .notificationType(EmailNotificationEvent.TYPE_NEW_DEVICE_LOGIN)
                .recipientEmail(user.getEmail())
                .recipientName(user.getFullName())
                .username(user.getUsername())
                .templateData(Map.of(
                        "deviceName", device,
                        "platform", platform,
                        "ipAddress", event.getIpAddress() != null ? event.getIpAddress() : "unknown",
                        "occurredAt", time.format(DISPLAY_FMT)
                ))
                .build();

        authKafkaEventPublisher.publishEmailNow(alert);
        log.info("[SECURITY ALERT] Dispatched NEW_DEVICE_LOGIN alert for user='{}' device='{}' ({})",
                user.getUsername(), device, platform);
    }

    private void detectBruteForceSpike(AuthAuditEvent event) {
        String userKey = event.getUsername() != null ? event.getUsername().trim().toLowerCase() : "unknown";
        String ipKey = event.getIpAddress() != null ? event.getIpAddress().trim() : "unknown";
        long attempts = idempotencyStore.incrementCounter(
                "bruteforce:" + userKey + ":" + ipKey,
                Duration.ofSeconds(Math.max(30, bruteForceWindowSeconds))
        );
        if (attempts >= bruteForceThreshold) {
            log.warn("[SECURITY ANOMALY] Brute-force login spike detected: user='{}' ip={} attempts={} windowSec={}",
                    userKey, ipKey, attempts, bruteForceWindowSeconds);
        }
    }
}
