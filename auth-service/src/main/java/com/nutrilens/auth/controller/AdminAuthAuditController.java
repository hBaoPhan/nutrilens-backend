package com.nutrilens.auth.controller;

import com.nutrilens.auth.dto.ActiveSessionResponseDTO;
import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.LoginAuditLogResponseDTO;
import com.nutrilens.auth.security.ClientMetadataExtractor;
import com.nutrilens.auth.service.impl.LoginAuditService;
import com.nutrilens.common.security.SecurityHeaderUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Strictly ADMIN-ONLY endpoints for inspecting login audit logs (device, IP, timestamp)
 * and managing/revoking active refresh-token sessions.
 * Protected at both API Gateway (/api/v1/admin/**) and auth-service RBAC layers.
 */
@RestController
@RequestMapping("/api/v1/admin/auth")
@RequiredArgsConstructor
public class AdminAuthAuditController {

    private final LoginAuditService loginAuditService;

    @GetMapping("/login-history")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<LoginAuditLogResponseDTO>> getLoginHistory(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String eventType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        return ResponseEntity.ok(loginAuditService.getLoginHistory(username, eventType, page, size));
    }

    @GetMapping("/sessions")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<ActiveSessionResponseDTO>> getActiveSessions(
            @RequestParam(required = false) String username,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        return ResponseEntity.ok(loginAuditService.getActiveSessions(username));
    }

    @DeleteMapping("/sessions/{sessionId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> revokeSession(
            @PathVariable Long sessionId,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            HttpServletRequest httpRequest) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        String adminUser = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        ClientRequestMetadata adminMeta = ClientMetadataExtractor.extract(httpRequest);
        loginAuditService.revokeSessionById(sessionId, adminUser, adminMeta);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Session revoked successfully",
                "sessionId", sessionId
        ));
    }
}
