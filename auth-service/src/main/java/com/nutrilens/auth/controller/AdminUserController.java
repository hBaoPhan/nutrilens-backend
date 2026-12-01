package com.nutrilens.auth.controller;

import com.nutrilens.auth.dto.AdminUserPageResponseDTO;
import com.nutrilens.auth.dto.AdminUserResponseDTO;
import com.nutrilens.auth.dto.UpdateUserRoleRequestDTO;
import com.nutrilens.auth.dto.UpdateUserStatusRequestDTO;
import com.nutrilens.auth.service.AdminUserService;
import com.nutrilens.common.dto.response.UserAnalyticsSummaryDTO;
import com.nutrilens.common.security.SecurityHeaderUtils;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @Value("${security.internal-token}")
    private String internalServiceToken;

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/api/v1/admin/users")
    public ResponseEntity<AdminUserPageResponseDTO> getUsers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(required = false) String fitnessGoal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize);

        AdminUserPageResponseDTO result = adminUserService.getUsers(search, role, isActive, fitnessGoal, pageable);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .body(result);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/api/v1/admin/users/{id}")
    public ResponseEntity<AdminUserResponseDTO> getUserById(
            @PathVariable Long id,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        return ResponseEntity.ok(adminUserService.getUserById(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/api/v1/admin/users/{id}/role")
    public ResponseEntity<AdminUserResponseDTO> updateUserRole(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRoleRequestDTO request,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        String actor = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        return ResponseEntity.ok(adminUserService.updateUserRole(id, request, actor));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/api/v1/admin/users/{id}/status")
    public ResponseEntity<AdminUserResponseDTO> updateUserStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequestDTO request,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        String actor = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        return ResponseEntity.ok(adminUserService.updateUserStatus(id, request, actor));
    }

    @Hidden
    @GetMapping("/api/v1/auth/internal/users/stats")
    public ResponseEntity<UserAnalyticsSummaryDTO> getInternalUserStats(
            @RequestParam(defaultValue = "7") int days,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        return ResponseEntity.ok(adminUserService.getUserAnalyticsSummary(days));
    }
}
