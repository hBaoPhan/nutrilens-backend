package com.nutrilens.auth.controller;

import com.nutrilens.auth.dto.AuthResponseDTO;
import com.nutrilens.auth.dto.ChangePasswordRequestDTO;
import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.GoogleAuthRequestDTO;
import com.nutrilens.auth.dto.LoginRequestDTO;
import com.nutrilens.auth.dto.LogoutRequestDTO;
import com.nutrilens.auth.dto.OtpRequestResponseDTO;
import com.nutrilens.auth.dto.RefreshTokenRequestDTO;
import com.nutrilens.auth.dto.RegisterRequestDTO;
import com.nutrilens.auth.dto.UpdateAccountInfoRequestDTO;
import com.nutrilens.auth.dto.UpdateProfileRequestDTO;
import com.nutrilens.auth.dto.VerifyRegistrationOtpRequestDTO;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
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

    @PostMapping("/register/request-otp")
    public ResponseEntity<OtpRequestResponseDTO> requestRegistrationOtp(
            @Valid @RequestBody RegisterRequestDTO request) {
        OtpRequestResponseDTO response = authService.requestRegistrationOtp(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/register/verify-otp")
    public ResponseEntity<AuthResponseDTO> verifyRegistrationOtp(
            @Valid @RequestBody VerifyRegistrationOtpRequestDTO request,
            HttpServletRequest httpRequest) {
        ClientRequestMetadata metadata = ClientMetadataExtractor.extract(httpRequest);
        AuthResponseDTO response = authService.verifyRegistrationOtp(request, metadata);
        response.setSuccess(true);
        response.setMessage("Xác thực OTP và đăng ký thành công");
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/google")
    public ResponseEntity<AuthResponseDTO> authenticateWithGoogle(
            @Valid @RequestBody GoogleAuthRequestDTO request,
            HttpServletRequest httpRequest) {
        ClientRequestMetadata metadata = ClientMetadataExtractor.extract(httpRequest);
        AuthResponseDTO response = authService.authenticateWithGoogle(request, metadata);
        response.setSuccess(true);
        response.setMessage("Đăng nhập Google thành công");
        return ResponseEntity.ok(response);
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

    @PutMapping("/account")
    @PreAuthorize("hasAnyRole('USER', 'NUTRITIONIST', 'ADMIN')")
    public ResponseEntity<AuthResponseDTO> updateAccountInfo(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            Authentication authentication,
            @Valid @RequestBody UpdateAccountInfoRequestDTO request) {
        String authenticatedUser = (gatewayUsername != null && !gatewayUsername.isBlank())
                ? gatewayUsername
                : (authentication != null ? authentication.getName() : null);
        String resolvedRole = resolveEffectiveRole(gatewayRole, authentication);

        String targetUser = SecurityHeaderUtils.resolveTargetUsername(null, authenticatedUser, resolvedRole);
        SecurityHeaderUtils.requireRole(
                resolvedRole,
                SecurityHeaderUtils.ROLE_USER,
                SecurityHeaderUtils.ROLE_NUTRITIONIST,
                SecurityHeaderUtils.ROLE_ADMIN
        );

        AuthResponseDTO updated = authService.updateAccountInfo(targetUser, request);
        updated.setSuccess(true);
        updated.setMessage("Cập nhật thông tin tài khoản thành công");
        return ResponseEntity.ok(updated);
    }

    @PutMapping("/change-password")
    @PreAuthorize("hasAnyRole('USER', 'NUTRITIONIST', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> changePassword(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            Authentication authentication,
            @Valid @RequestBody ChangePasswordRequestDTO request,
            HttpServletRequest httpRequest) {
        String authenticatedUser = (gatewayUsername != null && !gatewayUsername.isBlank())
                ? gatewayUsername
                : (authentication != null ? authentication.getName() : null);
        String resolvedRole = resolveEffectiveRole(gatewayRole, authentication);

        String targetUser = SecurityHeaderUtils.resolveTargetUsername(null, authenticatedUser, resolvedRole);
        SecurityHeaderUtils.requireRole(
                resolvedRole,
                SecurityHeaderUtils.ROLE_USER,
                SecurityHeaderUtils.ROLE_NUTRITIONIST,
                SecurityHeaderUtils.ROLE_ADMIN
        );

        ClientRequestMetadata metadata = ClientMetadataExtractor.extract(httpRequest);
        authService.changePassword(targetUser, request, metadata);

        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Đổi mật khẩu thành công"
        ));
    }

    private String resolveEffectiveRole(String gatewayRole, Authentication authentication) {
        if (gatewayRole != null && !gatewayRole.isBlank()) {
            return gatewayRole.trim();
        }
        if (authentication != null && authentication.getAuthorities() != null) {
            return authentication.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .filter(a -> a != null && !a.isBlank())
                    .findFirst()
                    .orElse(null);
        }
        return null;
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
