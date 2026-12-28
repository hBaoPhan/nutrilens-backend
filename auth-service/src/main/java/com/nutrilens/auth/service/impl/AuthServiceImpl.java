package com.nutrilens.auth.service.impl;

import com.nutrilens.auth.dto.AuthResponseDTO;
import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.GoogleAuthRequestDTO;
import com.nutrilens.auth.dto.LoginRequestDTO;
import com.nutrilens.auth.dto.LogoutRequestDTO;
import com.nutrilens.auth.dto.OtpRequestResponseDTO;
import com.nutrilens.auth.dto.RefreshTokenRequestDTO;
import com.nutrilens.auth.dto.RegisterRequestDTO;
import com.nutrilens.auth.dto.UpdateProfileRequestDTO;
import com.nutrilens.auth.dto.VerifyRegistrationOtpRequestDTO;
import com.nutrilens.auth.entity.RefreshToken;
import com.nutrilens.auth.entity.User;
import com.nutrilens.auth.event.AuthKafkaEventPublisher;
import com.nutrilens.auth.repository.RefreshTokenRepository;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.auth.security.JwtTokenProvider;
import com.nutrilens.auth.security.TokenBlacklistService;
import com.nutrilens.auth.service.AuthService;
import com.nutrilens.auth.service.GoogleTokenVerifierService;
import com.nutrilens.auth.service.RegistrationOtpService;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.event.EmailNotificationEvent;
import com.nutrilens.common.event.UserProfileUpdatedEvent;
import com.nutrilens.common.exception.BadRequestException;
import com.nutrilens.common.exception.EntityNotFoundException;
import com.nutrilens.common.exception.UnauthorizedException;
import com.nutrilens.common.security.JwtUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthServiceImpl implements AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistService tokenBlacklistService;

    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    @Autowired(required = false)
    private LoginAuditService loginAuditService;

    @Autowired(required = false)
    private RegistrationOtpService registrationOtpService;

    @Autowired(required = false)
    private GoogleTokenVerifierService googleTokenVerifierService;

    @Autowired(required = false)
    private AuthKafkaEventPublisher authKafkaEventPublisher;

    @Value("${nutrilens.auth.security-email-alerts-enabled:true}")
    private boolean securityEmailAlertsEnabled = true;

    private static final DateTimeFormatter ALERT_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    @Override
    @Transactional
    public AuthResponseDTO login(LoginRequestDTO request, ClientRequestMetadata metadata) {
        log.info("[AUTH SERVICE] Login attempt for user: {}", request.getUsername());
        User user = userRepository.findByUsername(request.getUsername())
                .filter(User::getIsActive)
                .orElse(null);

        if (user == null) {
            recordAudit(null, request.getUsername(), "LOGIN_FAILED", metadata, "User not found or account inactive");
            throw new EntityNotFoundException("User not found or account inactive: " + request.getUsername());
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            log.warn("[AUTH SERVICE] Invalid password for user: {}", request.getUsername());
            recordAudit(user.getId(), user.getUsername(), "LOGIN_FAILED", metadata, "Invalid password credentials");
            throw new UnauthorizedException("Invalid password credentials");
        }

        JwtTokenProvider.GeneratedToken generated = jwtTokenProvider.generateTokenWithMetadata(user);
        String refreshToken = issueRefreshToken(user, metadata, generated);
        recordAudit(user.getId(), user.getUsername(), "LOGIN_SUCCESS", metadata, null);
        log.info("[AUTH SERVICE] Login successful for user: {}", user.getUsername());
        return mapToAuthResponse(user, generated.token(), refreshToken);
    }

    @Override
    @Transactional
    public AuthResponseDTO register(RegisterRequestDTO request, ClientRequestMetadata metadata) {
        log.info("[AUTH SERVICE] Registering new user: {}, email: {}", request.getUsername(), request.getEmail());
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new BadRequestException("Username is already taken");
        }
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new BadRequestException("Email is already registered");
        }

        User newUser = User.builder()
                .username(request.getUsername())
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName())
                .weightKg(request.getWeightKg() != null ? request.getWeightKg() : new BigDecimal("65.00"))
                .heightCm(new BigDecimal("170.00"))
                .dailyCalorieGoal(2000)
                .gender("MALE")
                .age(25)
                .activityLevel("SEDENTARY")
                .fitnessGoal("MAINTAIN")
                .role("ROLE_USER")
                .isActive(true)
                .build();

        User savedUser = userRepository.save(newUser);
        publishUserProfileUpdated(savedUser);
        JwtTokenProvider.GeneratedToken generated = jwtTokenProvider.generateTokenWithMetadata(savedUser);
        String refreshToken = issueRefreshToken(savedUser, metadata, generated);
        recordAudit(savedUser.getId(), savedUser.getUsername(), "REGISTER_SUCCESS", metadata, null);
        return mapToAuthResponse(savedUser, generated.token(), refreshToken);
    }

    @Override
    public OtpRequestResponseDTO requestRegistrationOtp(RegisterRequestDTO request) {
        if (registrationOtpService == null) {
            throw new BadRequestException("Dịch vụ xác thực OTP hiện không khả dụng");
        }
        return registrationOtpService.requestOtp(request);
    }

    @Override
    @Transactional
    public AuthResponseDTO verifyRegistrationOtp(VerifyRegistrationOtpRequestDTO request, ClientRequestMetadata metadata) {
        if (registrationOtpService == null) {
            throw new BadRequestException("Dịch vụ xác thực OTP hiện không khả dụng");
        }
        RegistrationOtpService.PendingRegistration pending = registrationOtpService.verifyAndConsumeOtp(
                request.getEmail(),
                request.getOtpCode()
        );

        if (userRepository.existsByUsername(pending.getUsername())) {
            throw new BadRequestException("Tên đăng nhập đã được sử dụng");
        }
        if (userRepository.existsByEmailIgnoreCase(pending.getEmail())) {
            throw new BadRequestException("Email đã được đăng ký tài khoản");
        }

        User newUser = User.builder()
                .username(pending.getUsername())
                .email(pending.getEmail())
                .passwordHash(pending.getPasswordHash())
                .fullName(pending.getFullName())
                .weightKg(pending.getWeightKg() != null ? pending.getWeightKg() : new BigDecimal("65.00"))
                .heightCm(new BigDecimal("170.00"))
                .dailyCalorieGoal(2000)
                .gender("MALE")
                .age(25)
                .activityLevel("SEDENTARY")
                .fitnessGoal("MAINTAIN")
                .role("ROLE_USER")
                .isActive(true)
                .authProvider("LOCAL")
                .emailVerified(true)
                .build();

        User savedUser = userRepository.save(newUser);
        publishUserProfileUpdated(savedUser);
        JwtTokenProvider.GeneratedToken generated = jwtTokenProvider.generateTokenWithMetadata(savedUser);
        String refreshToken = issueRefreshToken(savedUser, metadata, generated);
        recordAudit(savedUser.getId(), savedUser.getUsername(), "REGISTER_OTP_SUCCESS", metadata, null);
        log.info("[AUTH SERVICE] Verified email OTP and registered user '{}'", savedUser.getUsername());
        return mapToAuthResponse(savedUser, generated.token(), refreshToken);
    }

    @Override
    @Transactional
    public AuthResponseDTO authenticateWithGoogle(GoogleAuthRequestDTO request, ClientRequestMetadata metadata) {
        if (googleTokenVerifierService == null) {
            throw new BadRequestException("Dịch vụ đăng nhập Google chưa được kích hoạt");
        }
        GoogleTokenVerifierService.VerifiedGoogleUser googleUser =
                googleTokenVerifierService.verifyIdToken(request.getIdToken());

        User user = userRepository.findByGoogleSub(googleUser.sub()).orElse(null);
        boolean isNewUser = false;

        if (user != null) {
            if (!Boolean.TRUE.equals(user.getIsActive())) {
                recordAudit(user.getId(), user.getUsername(), "GOOGLE_LOGIN_FAILED", metadata, "Account is locked");
                throw new UnauthorizedException("Tài khoản của bạn đã bị khóa");
            }
        } else {
            User existingByEmail = userRepository.findByEmailIgnoreCase(googleUser.email()).orElse(null);
            if (existingByEmail != null) {
                if (!Boolean.TRUE.equals(existingByEmail.getIsActive())) {
                    recordAudit(existingByEmail.getId(), existingByEmail.getUsername(), "GOOGLE_LOGIN_FAILED", metadata, "Account is locked");
                    throw new UnauthorizedException("Tài khoản của bạn đã bị khóa");
                }
                existingByEmail.setGoogleSub(googleUser.sub());
                existingByEmail.setEmailVerified(true);
                if ("LOCAL".equalsIgnoreCase(existingByEmail.getAuthProvider())) {
                    existingByEmail.setAuthProvider("LOCAL_GOOGLE");
                }
                user = userRepository.save(existingByEmail);
            } else {
                isNewUser = true;
                String generatedUsername = generateUniqueUsernameFromEmail(googleUser.email());
                byte[] randomPassBytes = new byte[32];
                SECURE_RANDOM.nextBytes(randomPassBytes);
                String unusablePasswordHash = passwordEncoder.encode(
                        Base64.getUrlEncoder().withoutPadding().encodeToString(randomPassBytes)
                );

                User newUser = User.builder()
                        .username(generatedUsername)
                        .email(googleUser.email())
                        .passwordHash(unusablePasswordHash)
                        .fullName(googleUser.fullName().length() > 100
                                ? googleUser.fullName().substring(0, 100)
                                : googleUser.fullName())
                        .weightKg(new BigDecimal("65.00"))
                        .heightCm(new BigDecimal("170.00"))
                        .dailyCalorieGoal(2000)
                        .gender("MALE")
                        .age(25)
                        .activityLevel("SEDENTARY")
                        .fitnessGoal("MAINTAIN")
                        .role("ROLE_USER")
                        .isActive(true)
                        .authProvider("GOOGLE")
                        .googleSub(googleUser.sub())
                        .emailVerified(true)
                        .build();

                user = userRepository.save(newUser);
                publishUserProfileUpdated(user);
            }
        }

        JwtTokenProvider.GeneratedToken generated = jwtTokenProvider.generateTokenWithMetadata(user);
        String refreshToken = issueRefreshToken(user, metadata, generated);
        String eventType = isNewUser ? "GOOGLE_REGISTER_SUCCESS" : "GOOGLE_LOGIN_SUCCESS";
        recordAudit(user.getId(), user.getUsername(), eventType, metadata, null);
        log.info("[AUTH SERVICE] {} for user '{}'", eventType, user.getUsername());
        return mapToAuthResponse(user, generated.token(), refreshToken);
    }

    private String generateUniqueUsernameFromEmail(String email) {
        String localPart = (email != null && email.contains("@")) ? email.split("@", 2)[0] : "nutriuser";
        String base = localPart.toLowerCase().replaceAll("[^a-z0-9_]", "");
        if (base.length() < 3) {
            base = "user" + base;
        }
        if (base.length() > 36) {
            base = base.substring(0, 36);
        }
        String candidate = base;
        int attempt = 0;
        while (userRepository.existsByUsername(candidate)) {
            attempt++;
            candidate = base + "_" + (100 + SECURE_RANDOM.nextInt(900));
            if (attempt > 20) {
                candidate = "u_" + Long.toHexString(System.currentTimeMillis());
                break;
            }
        }
        return candidate;
    }

    @Override
    @Transactional
    public AuthResponseDTO refreshToken(RefreshTokenRequestDTO request, ClientRequestMetadata metadata) {
        String rawRefresh = request.getRefreshToken().trim();
        String hash = JwtUtils.sha256Hex(rawRefresh);

        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized: Invalid refresh token"));

        if (Boolean.TRUE.equals(stored.getRevoked())) {
            // Replay of an already-rotated/revoked refresh token -> blacklist all active access JWTs & revoke all sessions
            revokeAllActiveSessionsAndBlacklist(stored.getUserId());
            log.warn("[AUTH SERVICE] Refresh token replay detected for userId={}; revoked & blacklisted all active sessions", stored.getUserId());
            recordAudit(stored.getUserId(), "user#" + stored.getUserId(), "REFRESH_REPLAY_DETECTED", metadata,
                    "Revoked refresh token replayed; all active sessions invalidated");
            userRepository.findById(stored.getUserId()).ifPresent(u ->
                    publishSecurityAlertEmailNow(u, EmailNotificationEvent.TYPE_SESSION_REPLAY_ALERT, metadata));
            throw new UnauthorizedException("Unauthorized: Refresh token has been revoked");
        }

        if (stored.getExpiresAt().isBefore(LocalDateTime.now())) {
            stored.setRevoked(true);
            refreshTokenRepository.save(stored);
            tokenBlacklistService.blacklistByJti(stored.getAccessTokenJti(), stored.getAccessTokenExpiresAt());
            throw new UnauthorizedException("Unauthorized: Refresh token has expired");
        }

        User user = userRepository.findById(stored.getUserId())
                .filter(User::getIsActive)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized: User account is inactive"));

        // Rotate refresh token: revoke old session, blacklist its old Access JWT (if still unexpired), and issue a fresh pair
        stored.setRevoked(true);
        refreshTokenRepository.save(stored);
        tokenBlacklistService.blacklistByJti(stored.getAccessTokenJti(), stored.getAccessTokenExpiresAt());

        JwtTokenProvider.GeneratedToken generated = jwtTokenProvider.generateTokenWithMetadata(user);
        String newRefreshToken = issueRefreshToken(user, metadata, generated);
        recordAudit(user.getId(), user.getUsername(), "REFRESH_SUCCESS", metadata, null);
        log.info("[AUTH SERVICE] Rotated refresh token for user: {}", user.getUsername());
        return mapToAuthResponse(user, generated.token(), newRefreshToken);
    }

    @Override
    @Transactional
    public void logout(String username, String authorizationHeader, LogoutRequestDTO request, ClientRequestMetadata metadata) {
        tokenBlacklistService.blacklistAccessToken(authorizationHeader);

        Long resolvedUserId = null;
        if (request != null && request.getRefreshToken() != null && !request.getRefreshToken().isBlank()) {
            String hash = JwtUtils.sha256Hex(request.getRefreshToken().trim());
            var found = refreshTokenRepository.findByTokenHash(hash);
            if (found.isPresent()) {
                RefreshToken rt = found.get();
                resolvedUserId = rt.getUserId();
                rt.setRevoked(true);
                refreshTokenRepository.save(rt);
                tokenBlacklistService.blacklistByJti(rt.getAccessTokenJti(), rt.getAccessTokenExpiresAt());
            }
        } else if (username != null && !username.isBlank()) {
            var optUser = userRepository.findByUsername(username.trim());
            if (optUser.isPresent()) {
                resolvedUserId = optUser.get().getId();
                revokeAllActiveSessionsAndBlacklist(resolvedUserId);
            }
        }
        recordAudit(resolvedUserId, username, "LOGOUT", metadata, null);
        log.info("[AUTH SERVICE] Logout completed for user: {}", username);
    }

    private void revokeAllActiveSessionsAndBlacklist(Long userId) {
        var activeTokens = refreshTokenRepository.findByUserIdAndRevokedFalse(userId);
        tokenBlacklistService.blacklistRefreshTokens(activeTokens);
        refreshTokenRepository.revokeAllActiveByUserId(userId);
    }

    private void recordAudit(Long userId, String username, String eventType, ClientRequestMetadata metadata, String failureReason) {
        if (loginAuditService != null) {
            loginAuditService.recordEvent(userId, username, eventType, metadata, failureReason);
        }
    }

    private String issueRefreshToken(User user, ClientRequestMetadata metadata, JwtTokenProvider.GeneratedToken accessToken) {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hash = JwtUtils.sha256Hex(rawToken);
        long ttlSeconds = Math.max(60L, jwtTokenProvider.getRefreshExpirationMs() / 1000L);
        ClientRequestMetadata safeMeta = metadata != null ? metadata : ClientRequestMetadata.unknown();

        RefreshToken entity = RefreshToken.builder()
                .userId(user.getId())
                .tokenHash(hash)
                .expiresAt(LocalDateTime.now().plusSeconds(ttlSeconds))
                .revoked(false)
                .ipAddress(safeMeta.getIpAddress())
                .deviceName(safeMeta.getDeviceName())
                .platform(safeMeta.getPlatform())
                .accessTokenJti(accessToken != null ? accessToken.jti() : null)
                .accessTokenExpiresAt(accessToken != null ? accessToken.expiresAt() : null)
                .build();
        refreshTokenRepository.save(entity);
        return rawToken;
    }

    @Override
    @Transactional(readOnly = true)
    public AuthResponseDTO getCurrentUser(String username) {
        User user = userRepository.findByUsername(username)
                .filter(User::getIsActive)
                .orElseThrow(() -> new EntityNotFoundException("User not found: " + username));
        return mapToAuthResponse(user, null, null);
    }

    @Override
    @Transactional
    public AuthResponseDTO updateProfile(String username, UpdateProfileRequestDTO request) {
        log.info("[AUTH SERVICE] Updating profile for user '{}'", username);
        User user = userRepository.findByUsername(username)
                .filter(User::getIsActive)
                .orElseThrow(() -> new EntityNotFoundException("User not found: " + username));

        user.setWeightKg(request.getWeightKg());
        user.setHeightCm(request.getHeightCm());
        user.setDailyCalorieGoal(request.getDailyCalorieGoal());

        if (request.getGender() != null && !request.getGender().isBlank()) {
            user.setGender(request.getGender().toUpperCase());
        }
        if (request.getAge() != null && request.getAge() > 0) {
            user.setAge(request.getAge());
        }
        if (request.getActivityLevel() != null && !request.getActivityLevel().isBlank()) {
            user.setActivityLevel(request.getActivityLevel());
        }
        if (request.getFitnessGoal() != null && !request.getFitnessGoal().isBlank()) {
            user.setFitnessGoal(request.getFitnessGoal());
        }
        if (request.getHealthConditions() != null) {
            user.setHealthConditions(normalizeCodeList(request.getHealthConditions()));
        }
        if (request.getAllergies() != null) {
            user.setAllergies(normalizeAllergyList(request.getAllergies()));
        }

        User updatedUser = userRepository.save(user);
        publishUserProfileUpdated(updatedUser);
        return mapToAuthResponse(updatedUser, null, null);
    }

    @Override
    @Transactional
    public AuthResponseDTO updateAccountInfo(String username, com.nutrilens.auth.dto.UpdateAccountInfoRequestDTO request) {
        log.info("[AUTH SERVICE] Updating account info (fullName/email) for user '{}'", username);
        User user = userRepository.findByUsername(username)
                .filter(User::getIsActive)
                .orElseThrow(() -> new EntityNotFoundException("Không tìm thấy tài khoản: " + username));

        String cleanFullName = request.getFullName().trim();
        String cleanEmail = request.getEmail().trim().toLowerCase();

        if (!cleanEmail.equalsIgnoreCase(user.getEmail()) && userRepository.existsByEmail(cleanEmail)) {
            throw new BadRequestException("Email này đã được sử dụng bởi tài khoản khác");
        }

        user.setFullName(cleanFullName);
        user.setEmail(cleanEmail);

        User updatedUser = userRepository.save(user);
        publishUserProfileUpdated(updatedUser);
        return mapToAuthResponse(updatedUser, null, null);
    }

    @Override
    @Transactional
    public void changePassword(String username, com.nutrilens.auth.dto.ChangePasswordRequestDTO request, ClientRequestMetadata metadata) {
        log.info("[AUTH SERVICE] Changing password for user '{}'", username);
        User user = userRepository.findByUsername(username)
                .filter(User::getIsActive)
                .orElseThrow(() -> new EntityNotFoundException("Không tìm thấy tài khoản: " + username));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            recordAudit(user.getId(), user.getUsername(), "PASSWORD_CHANGE_FAILED", metadata,
                    "Invalid current password");
            throw new BadRequestException("Mật khẩu hiện tại không chính xác");
        }
        if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Mật khẩu mới phải khác mật khẩu hiện tại");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        // Invalidate all existing refresh-token sessions and blacklist their Access JWTs across devices
        revokeAllActiveSessionsAndBlacklist(user.getId());
        recordAudit(user.getId(), user.getUsername(), "PASSWORD_CHANGED", metadata, null);
        publishSecurityAlertEmailAfterCommit(user, EmailNotificationEvent.TYPE_PASSWORD_CHANGED, metadata);
        log.info("[AUTH SERVICE] Password changed and all active sessions revoked & blacklisted for user '{}'", user.getUsername());
    }

    private void publishSecurityAlertEmailAfterCommit(User user, String alertType, ClientRequestMetadata metadata) {
        if (!securityEmailAlertsEnabled || eventPublisher == null || user == null
                || user.getEmail() == null || user.getEmail().isBlank()) {
            return;
        }
        eventPublisher.publishEvent(buildSecurityAlertEvent(user, alertType, metadata));
    }

    private void publishSecurityAlertEmailNow(User user, String alertType, ClientRequestMetadata metadata) {
        if (!securityEmailAlertsEnabled || authKafkaEventPublisher == null || user == null
                || user.getEmail() == null || user.getEmail().isBlank()) {
            return;
        }
        authKafkaEventPublisher.publishEmailNow(buildSecurityAlertEvent(user, alertType, metadata));
    }

    private EmailNotificationEvent buildSecurityAlertEvent(User user, String alertType, ClientRequestMetadata metadata) {
        ClientRequestMetadata safeMeta = metadata != null ? metadata : ClientRequestMetadata.unknown();
        return EmailNotificationEvent.builder()
                .notificationType(alertType)
                .recipientEmail(user.getEmail())
                .recipientName(user.getFullName())
                .username(user.getUsername())
                .templateData(Map.of(
                        "deviceName", safeMeta.getDeviceName() != null ? safeMeta.getDeviceName() : "Unknown Device",
                        "platform", safeMeta.getPlatform() != null ? safeMeta.getPlatform() : "UNKNOWN",
                        "ipAddress", safeMeta.getIpAddress() != null ? safeMeta.getIpAddress() : "unknown",
                        "occurredAt", LocalDateTime.now().format(ALERT_TIME_FMT)
                ))
                .build();
    }

    private void publishUserProfileUpdated(User user) {
        if (eventPublisher == null || user == null) {
            return;
        }
        eventPublisher.publishEvent(UserProfileUpdatedEvent.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole())
                .weightKg(user.getWeightKg())
                .heightCm(user.getHeightCm())
                .dailyCalorieGoal(user.getDailyCalorieGoal())
                .gender(user.getGender())
                .age(user.getAge())
                .activityLevel(user.getActivityLevel())
                .fitnessGoal(user.getFitnessGoal())
                .healthConditions(user.getHealthConditions() != null ? user.getHealthConditions() : "")
                .allergies(user.getAllergies() != null ? user.getAllergies() : "")
                .build());
    }

    private String normalizeCodeList(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return java.util.Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toUpperCase)
                .distinct()
                .collect(java.util.stream.Collectors.joining(","));
    }

    /**
     * Normalizes allergy CSV entries supporting optional severity suffixes
     * (e.g. "SEAFOOD:SEVERE,DAIRY:MILD,PEANUT"). Deduplicates by base allergen
     * code and retains SEVERE if a duplicate has mixed severities.
     */
    private String normalizeAllergyList(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        java.util.Map<String, String> normalized = new java.util.LinkedHashMap<>();
        for (String token : raw.split(",")) {
            String trimmed = token.trim().toUpperCase(java.util.Locale.ROOT);
            if (trimmed.isEmpty() || "NONE".equals(trimmed)) {
                continue;
            }
            String[] parts = trimmed.split(":", 2);
            String code = parts[0].trim();
            if (code.isEmpty() || !code.matches("^[A-Z0-9_]+$")) {
                continue;
            }
            String severity = (parts.length > 1 && "MILD".equals(parts[1].trim())) ? "MILD" : "SEVERE";
            String existing = normalized.get(code);
            if (existing == null || "SEVERE".equals(severity)) {
                normalized.put(code, severity);
            }
        }
        return normalized.entrySet().stream()
                .map(e -> "MILD".equals(e.getValue()) ? e.getKey() + ":MILD" : e.getKey())
                .collect(java.util.stream.Collectors.joining(","));
    }

    @Override
    @Transactional(readOnly = true)
    public UserSummaryDTO getUserSummary(String username) {
        User user = userRepository.findByUsername(username)
                .filter(User::getIsActive)
                .orElseThrow(() -> new EntityNotFoundException("User not found: " + username));
        return mapToSummary(user);
    }

    @Override
    @Transactional(readOnly = true)
    public UserSummaryDTO getUserSummaryById(Long id) {
        User user = userRepository.findById(id)
                .filter(User::getIsActive)
                .orElseThrow(() -> new EntityNotFoundException("User ID not found: " + id));
        return mapToSummary(user);
    }

    @Override
    @Transactional(readOnly = true)
    public long countActiveUsers() {
        return userRepository.countByIsActiveTrue();
    }

    private AuthResponseDTO mapToAuthResponse(User user, String token, String refreshToken) {
        return AuthResponseDTO.builder()
                .token(token)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .userId(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole())
                .weightKg(user.getWeightKg())
                .heightCm(user.getHeightCm())
                .dailyCalorieGoal(user.getDailyCalorieGoal())
                .gender(user.getGender())
                .age(user.getAge())
                .activityLevel(user.getActivityLevel())
                .fitnessGoal(user.getFitnessGoal())
                .healthConditions(user.getHealthConditions() != null ? user.getHealthConditions() : "")
                .allergies(user.getAllergies() != null ? user.getAllergies() : "")
                .authProvider(user.getAuthProvider() != null ? user.getAuthProvider() : "LOCAL")
                .emailVerified(Boolean.TRUE.equals(user.getEmailVerified()))
                .build();
    }

    private UserSummaryDTO mapToSummary(User user) {
        return UserSummaryDTO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .weightKg(user.getWeightKg() != null ? user.getWeightKg().doubleValue() : 65.0)
                .heightCm(user.getHeightCm() != null ? user.getHeightCm().doubleValue() : 170.0)
                .gender(user.getGender())
                .dailyCalorieGoal(user.getDailyCalorieGoal())
                .age(user.getAge())
                .activityLevel(user.getActivityLevel())
                .fitnessGoal(user.getFitnessGoal())
                .healthConditions(user.getHealthConditions() != null ? user.getHealthConditions() : "")
                .allergies(user.getAllergies() != null ? user.getAllergies() : "")
                .role(user.getRole())
                .build();
    }
}
