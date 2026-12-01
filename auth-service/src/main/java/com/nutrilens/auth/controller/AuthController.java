package com.nutrilens.auth.controller;

import com.nutrilens.auth.dto.AuthResponseDTO;
import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.LoginRequestDTO;
import com.nutrilens.auth.dto.LogoutRequestDTO;
import com.nutrilens.auth.dto.RefreshTokenRequestDTO;
import com.nutrilens.auth.dto.RegisterRequestDTO;
import com.nutrilens.auth.dto.UpdateProfileRequestDTO;
import com.nutrilens.auth.security.ClientMetadataExtractor;
import com.nutrilens.auth.service.AuthService;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.security.SecurityHeaderUtils;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {

    private final AuthService authService;

    @Value("${security.internal-token}")
    private String internalServiceToken;

    @PostMapping("/login")
    public ResponseEntity<AuthResponseDTO> login(
            @Valid @RequestBody LoginRequestDTO request,
            HttpServletRequest httpRequest) {
        ClientRequestMetadata metadata = ClientMetadataExtractor.extract(httpRequest);
        AuthResponseDTO response = authService.login(request, metadata);
        response.setSuccess(true);
        response.setMessage("Login successful");
        return ResponseEntity.ok(response);
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponseDTO> register(
            @Valid @RequestBody RegisterRequestDTO request,
            HttpServletRequest httpRequest) {
        ClientRequestMetadata metadata = ClientMetadataExtractor.extract(httpRequest);
        AuthResponseDTO response = authService.register(request, metadata);
        response.setSuccess(true);
        response.setMessage("User registered successfully");
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponseDTO> refreshToken(
            @Valid @RequestBody RefreshTokenRequestDTO request,
            HttpServletRequest httpRequest) {
        ClientRequestMetadata metadata = ClientMetadataExtractor.extract(httpRequest);
        AuthResponseDTO response = authService.refreshToken(request, metadata);
        response.setSuccess(true);
        response.setMessage("Token refreshed successfully");
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader,
            Authentication authentication,
            @RequestBody(required = false) LogoutRequestDTO request,
            HttpServletRequest httpRequest) {
        String authenticatedUser = (gatewayUsername != null && !gatewayUsername.isBlank())
                ? gatewayUsername
                : (authentication != null ? authentication.getName() : null);
        ClientRequestMetadata metadata = ClientMetadataExtractor.extract(httpRequest);
        authService.logout(authenticatedUser, authorizationHeader, request, metadata);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Logged out successfully"
        ));
    }

    @GetMapping("/profile")
    public ResponseEntity<AuthResponseDTO> getProfile(
            @RequestParam(required = false) String username,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            Authentication authentication) {
        String authenticatedUser = (gatewayUsername != null && !gatewayUsername.isBlank())
                ? gatewayUsername
                : (authentication != null ? authentication.getName() : null);

        String targetUser = SecurityHeaderUtils.resolveTargetUsername(username, authenticatedUser, gatewayRole);

        AuthResponseDTO profile = authService.getCurrentUser(targetUser);
        profile.setSuccess(true);
        profile.setMessage("User profile retrieved");
        return ResponseEntity.ok(profile);
    }

    @GetMapping("/me")
    public ResponseEntity<AuthResponseDTO> getCurrentAuthenticatedUser(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            Authentication authentication) {
        return getProfile(null, gatewayUsername, gatewayRole, authentication);
    }

    @PutMapping("/profile")
    public ResponseEntity<AuthResponseDTO> updateProfile(
            @RequestParam(required = false) String username,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            Authentication authentication,
            @Valid @RequestBody UpdateProfileRequestDTO request) {
        String authenticatedUser = (gatewayUsername != null && !gatewayUsername.isBlank())
                ? gatewayUsername
                : (authentication != null ? authentication.getName() : null);

        String targetUser = SecurityHeaderUtils.resolveTargetUsername(username, authenticatedUser, gatewayRole);

        AuthResponseDTO updated = authService.updateProfile(targetUser, request);
        updated.setSuccess(true);
        updated.setMessage("Profile updated successfully");
        return ResponseEntity.ok(updated);
    }

    // =========================================================================
    // Internal Microservice Endpoints (Invoked via RestClient / AI Service)
    // =========================================================================
    @Hidden
    @GetMapping("/internal/users/{username}")
    public ResponseEntity<UserSummaryDTO> getInternalUserSummary(
            @PathVariable String username,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        UserSummaryDTO summary = authService.getUserSummary(username);
        return ResponseEntity.ok(summary);
    }

    @Hidden
    @GetMapping("/internal/users/id/{id}")
    public ResponseEntity<UserSummaryDTO> getInternalUserSummaryById(
            @PathVariable Long id,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        UserSummaryDTO summary = authService.getUserSummaryById(id);
        return ResponseEntity.ok(summary);
    }

    @Hidden
    @GetMapping("/internal/users/count")
    public ResponseEntity<Long> countActiveUsers(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        return ResponseEntity.ok(authService.countActiveUsers());
    }
}
