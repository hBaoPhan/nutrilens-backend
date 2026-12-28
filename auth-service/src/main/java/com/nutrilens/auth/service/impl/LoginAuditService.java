package com.nutrilens.auth.service.impl;

import com.nutrilens.auth.dto.ActiveSessionResponseDTO;
import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.LoginAuditLogResponseDTO;
import com.nutrilens.auth.entity.LoginAuditLog;
import com.nutrilens.auth.entity.RefreshToken;
import com.nutrilens.auth.entity.User;
import com.nutrilens.auth.event.AuthKafkaEventPublisher;
import com.nutrilens.auth.repository.LoginAuditLogRepository;
import com.nutrilens.auth.repository.RefreshTokenRepository;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.auth.security.TokenBlacklistService;
import com.nutrilens.common.event.AuthAuditEvent;
import com.nutrilens.common.exception.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Publishes authentication audit trails asynchronously to Kafka (with automatic synchronous
 * REQUIRES_NEW persistence fallback when Kafka is disabled or unavailable so failed login
 * attempts are durably preserved even when caller transactions roll back).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LoginAuditService {

    private final LoginAuditLogRepository loginAuditLogRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;

    @Autowired(required = false)
    private TokenBlacklistService tokenBlacklistService;

    @Autowired(required = false)
    private AuthKafkaEventPublisher authKafkaEventPublisher;

    @Value("${nutrilens.auth.async-audit-enabled:true}")
    private boolean asyncAuditEnabled = true;

    public void setAuthKafkaEventPublisher(AuthKafkaEventPublisher authKafkaEventPublisher) {
        this.authKafkaEventPublisher = authKafkaEventPublisher;
    }

    public void setAsyncAuditEnabled(boolean asyncAuditEnabled) {
        this.asyncAuditEnabled = asyncAuditEnabled;
    }

    public void recordEvent(
            Long userId,
            String username,
            String eventType,
            ClientRequestMetadata metadata,
            String failureReason) {
        ClientRequestMetadata safeMeta = metadata != null ? metadata : ClientRequestMetadata.unknown();
        String safeUser = (username != null && !username.isBlank())
                ? username.trim().substring(0, Math.min(username.trim().length(), 50))
                : "unknown";
        String safeReason = (failureReason != null && failureReason.length() > 255)
                ? failureReason.substring(0, 255)
                : failureReason;

        AuthAuditEvent event = AuthAuditEvent.builder()
                .userId(userId)
                .username(safeUser)
                .eventType(eventType)
                .ipAddress(safeMeta.getIpAddress())
                .deviceName(safeMeta.getDeviceName())
                .platform(safeMeta.getPlatform())
                .userAgent(safeMeta.getUserAgent())
                .failureReason(safeReason)
                .loggedAt(LocalDateTime.now())
                .build();

        if (asyncAuditEnabled && authKafkaEventPublisher != null && authKafkaEventPublisher.publishAuditEvent(event)) {
            log.debug("[AUTH AUDIT] Enqueued async audit event={} user='{}' ip={}", eventType, safeUser, safeMeta.getIpAddress());
            return;
        }

        persistAuditEvent(event);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistAuditEvent(AuthAuditEvent event) {
        if (event == null) {
            return;
        }
        String safeUser = (event.getUsername() != null && !event.getUsername().isBlank())
                ? event.getUsername().trim().substring(0, Math.min(event.getUsername().trim().length(), 50))
                : "unknown";
        String safeReason = (event.getFailureReason() != null && event.getFailureReason().length() > 255)
                ? event.getFailureReason().substring(0, 255)
                : event.getFailureReason();

        LoginAuditLog entry = LoginAuditLog.builder()
                .userId(event.getUserId())
                .username(safeUser)
                .eventType(event.getEventType())
                .ipAddress(event.getIpAddress() != null ? event.getIpAddress() : "unknown")
                .deviceName(event.getDeviceName() != null ? event.getDeviceName() : "Unknown Device")
                .platform(event.getPlatform() != null ? event.getPlatform() : "UNKNOWN")
                .userAgent(event.getUserAgent())
                .failureReason(safeReason)
                .loggedAt(event.getLoggedAt() != null ? event.getLoggedAt() : LocalDateTime.now())
                .build();

        loginAuditLogRepository.save(entry);
        log.info("[AUTH AUDIT] event={} user='{}' ip={} device='{}' platform={}",
                entry.getEventType(), safeUser, entry.getIpAddress(), entry.getDeviceName(), entry.getPlatform());
    }

    @Transactional(readOnly = true)
    public Page<LoginAuditLogResponseDTO> getLoginHistory(String username, String eventType, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize);

        boolean hasUser = username != null && !username.isBlank();
        boolean hasEvent = eventType != null && !eventType.isBlank();

        Page<LoginAuditLog> logs;
        if (hasUser && hasEvent) {
            logs = loginAuditLogRepository.findByUsernameIgnoreCaseAndEventTypeIgnoreCaseOrderByLoggedAtDesc(
                    username.trim(), eventType.trim(), pageable);
        } else if (hasUser) {
            logs = loginAuditLogRepository.findByUsernameIgnoreCaseOrderByLoggedAtDesc(username.trim(), pageable);
        } else if (hasEvent) {
            logs = loginAuditLogRepository.findByEventTypeIgnoreCaseOrderByLoggedAtDesc(eventType.trim(), pageable);
        } else {
            logs = loginAuditLogRepository.findAllByOrderByLoggedAtDesc(pageable);
        }
        return logs.map(this::toAuditDto);
    }

    @Transactional(readOnly = true)
    public List<ActiveSessionResponseDTO> getActiveSessions(String username) {
        LocalDateTime now = LocalDateTime.now();
        List<RefreshToken> tokens;
        Map<Long, String> usernameById;

        if (username != null && !username.isBlank()) {
            User user = userRepository.findByUsername(username.trim())
                    .orElseThrow(() -> new EntityNotFoundException("User not found: " + username));
            tokens = refreshTokenRepository.findByUserIdAndRevokedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                    user.getId(), now);
            usernameById = Map.of(user.getId(), user.getUsername());
        } else {
            tokens = refreshTokenRepository.findByRevokedFalseAndExpiresAtAfterOrderByCreatedAtDesc(now);
            List<Long> userIds = tokens.stream().map(RefreshToken::getUserId).distinct().collect(Collectors.toList());
            usernameById = userRepository.findAllById(userIds).stream()
                    .collect(Collectors.toMap(User::getId, User::getUsername, (a, b) -> a));
        }

        return tokens.stream()
                .map(rt -> ActiveSessionResponseDTO.builder()
                        .sessionId(rt.getId())
                        .userId(rt.getUserId())
                        .username(usernameById.getOrDefault(rt.getUserId(), "user#" + rt.getUserId()))
                        .ipAddress(rt.getIpAddress() != null ? rt.getIpAddress() : "unknown")
                        .deviceName(rt.getDeviceName() != null ? rt.getDeviceName() : "Unknown Device")
                        .platform(rt.getPlatform() != null ? rt.getPlatform() : "UNKNOWN")
                        .createdAt(rt.getCreatedAt())
                        .expiresAt(rt.getExpiresAt())
                        .build())
                .collect(Collectors.toList());
    }

    @Transactional
    public void revokeSessionById(Long sessionId, String adminUsername, ClientRequestMetadata adminMetadata) {
        RefreshToken token = refreshTokenRepository.findById(sessionId)
                .orElseThrow(() -> new EntityNotFoundException("Active session not found with ID: " + sessionId));
        token.setRevoked(true);
        refreshTokenRepository.save(token);

        if (tokenBlacklistService != null) {
            tokenBlacklistService.blacklistByJti(token.getAccessTokenJti(), token.getAccessTokenExpiresAt());
        }

        String targetUsername = userRepository.findById(token.getUserId())
                .map(User::getUsername)
                .orElse("user#" + token.getUserId());
        recordEvent(token.getUserId(), targetUsername, "SESSION_REVOKED", adminMetadata,
                "Revoked by admin '" + adminUsername + "' (sessionId=" + sessionId + ")");
    }

    private LoginAuditLogResponseDTO toAuditDto(LoginAuditLog entity) {
        return LoginAuditLogResponseDTO.builder()
                .id(entity.getId())
                .userId(entity.getUserId())
                .username(entity.getUsername())
                .eventType(entity.getEventType())
                .ipAddress(entity.getIpAddress())
                .deviceName(entity.getDeviceName())
                .platform(entity.getPlatform())
                .userAgent(entity.getUserAgent())
                .failureReason(entity.getFailureReason())
                .loggedAt(entity.getLoggedAt())
                .build();
    }
}
