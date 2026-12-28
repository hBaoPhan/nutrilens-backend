package com.nutrilens.meal.controller;

import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.dto.NotificationInboxResponseDTO;
import com.nutrilens.meal.dto.UserNotificationResponseDTO;
import com.nutrilens.meal.service.UserNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Authenticated user inbox for event-driven clinical alerts, goal achievements, and streak milestones.
 * Enforces strict Anti-IDOR ownership checks via Gateway-verified identity headers.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class UserNotificationController {

    private final UserNotificationService notificationService;

    @GetMapping
    public ResponseEntity<NotificationInboxResponseDTO> getNotifications(
            @RequestParam(defaultValue = "20") int limit,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername) {
        String authenticatedUser = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        return ResponseEntity.ok(notificationService.getInbox(authenticatedUser, limit));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<UserNotificationResponseDTO> markAsRead(
            @PathVariable Long id,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        String authenticatedUser = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        return ResponseEntity.ok(notificationService.markAsRead(id, authenticatedUser, gatewayRole));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<Map<String, Object>> markAllAsRead(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername) {
        String authenticatedUser = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        int updated = notificationService.markAllAsRead(authenticatedUser);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "updatedCount", updated
        ));
    }
}
