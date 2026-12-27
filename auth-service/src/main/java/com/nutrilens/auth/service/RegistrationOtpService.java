package com.nutrilens.auth.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutrilens.auth.dto.OtpRequestResponseDTO;
import com.nutrilens.auth.dto.RegisterRequestDTO;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.common.exception.BadRequestException;
import com.nutrilens.common.security.JwtUtils;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages secure 6-digit email registration OTPs in Redis (with thread-safe in-memory fallback for unit tests).
 * Security properties:
 * - OTP is generated via SecureRandom and stored ONLY as SHA-256(email:otp), never plaintext.
 * - Password is BCrypt-encoded before storing in Redis pending registration cache.
 * - Enforces 60s resend cooldown, max 5 sends/hour, and max 5 verification attempts per OTP.
 */
@Service
@Slf4j
public class RegistrationOtpService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String KEY_PENDING_PREFIX = "nutrilens:auth:otp:reg:";
    private static final String KEY_COOLDOWN_PREFIX = "nutrilens:auth:otp:cooldown:";
    private static final String KEY_RATE_PREFIX = "nutrilens:auth:otp:rate:";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final BrevoEmailService brevoEmailService;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    @Value("${nutrilens.auth.otp.ttl-seconds:300}")
    private int otpTtlSeconds = 300;

    @Value("${nutrilens.auth.otp.resend-cooldown-seconds:60}")
    private int resendCooldownSeconds = 60;

    @Value("${nutrilens.auth.otp.max-per-hour:5}")
    private int maxPerHour = 5;

    @Value("${nutrilens.auth.otp.max-verify-attempts:5}")
    private int maxVerifyAttempts = 5;

    // Fallback storage when Redis is unavailable (e.g., standalone unit tests)
    private final Map<String, FallbackEntry> fallbackStore = new ConcurrentHashMap<>();

    public RegistrationOtpService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            BrevoEmailService brevoEmailService,
            ObjectMapper objectMapper) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.brevoEmailService = brevoEmailService;
        this.objectMapper = objectMapper;
    }

    public OtpRequestResponseDTO requestOtp(RegisterRequestDTO request) {
        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase();
        String fullName = request.getFullName().trim();

        if (userRepository.existsByUsername(username)) {
            throw new BadRequestException("Tên đăng nhập đã được sử dụng");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new BadRequestException("Email đã được đăng ký tài khoản");
        }

        if (isCooldownActive(email)) {
            throw new BadRequestException("Vui lòng đợi " + resendCooldownSeconds + " giây trước khi yêu cầu gửi lại mã OTP");
        }

        long hourlyCount = getHourlySendCount(email);
        if (hourlyCount >= maxPerHour) {
            throw new BadRequestException("Bạn đã yêu cầu gửi mã OTP quá nhiều lần trong 1 giờ. Vui lòng thử lại sau.");
        }

        String otpCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        String otpHash = hashOtp(email, otpCode);
        String encodedPassword = passwordEncoder.encode(request.getPassword());

        // Dispatch via Brevo BEFORE storing pending record so transient email errors don't lock cooldown
        int expiryMinutes = Math.max(1, otpTtlSeconds / 60);
        brevoEmailService.sendRegistrationOtpEmail(email, fullName, otpCode, expiryMinutes);

        PendingRegistration pending = PendingRegistration.builder()
                .username(username)
                .email(email)
                .fullName(fullName)
                .passwordHash(encodedPassword)
                .weightKg(request.getWeightKg())
                .otpHash(otpHash)
                .attempts(0)
                .build();

        savePending(email, pending);
        setCooldown(email);
        incrementHourlySendCount(email);

        return OtpRequestResponseDTO.builder()
                .success(true)
                .message("Mã OTP 6 số đã được gửi tới email của bạn")
                .email(email)
                .expiresInSeconds(otpTtlSeconds)
                .resendCooldownSeconds(resendCooldownSeconds)
                .build();
    }

    public PendingRegistration verifyAndConsumeOtp(String rawEmail, String rawOtpCode) {
        String email = rawEmail.trim().toLowerCase();
        String otpCode = rawOtpCode.trim();

        PendingRegistration pending = loadPending(email);
        if (pending == null) {
            throw new BadRequestException("Mã OTP đã hết hạn hoặc không tồn tại. Vui lòng yêu cầu gửi lại mã mới.");
        }

        String expectedHash = pending.getOtpHash();
        String actualHash = hashOtp(email, otpCode);
        boolean matched = expectedHash != null && MessageDigest.isEqual(
                expectedHash.getBytes(StandardCharsets.UTF_8),
                actualHash.getBytes(StandardCharsets.UTF_8)
        );

        if (!matched) {
            int nextAttempts = pending.getAttempts() + 1;
            if (nextAttempts >= maxVerifyAttempts) {
                deletePending(email);
                throw new BadRequestException("Bạn đã nhập sai mã OTP quá " + maxVerifyAttempts + " lần. Vui lòng yêu cầu mã mới.");
            }
            pending.setAttempts(nextAttempts);
            savePending(email, pending);
            int remaining = maxVerifyAttempts - nextAttempts;
            throw new BadRequestException("Mã OTP không chính xác. Còn " + remaining + " lần thử.");
        }

        // Single-use OTP: delete immediately upon verification
        deletePending(email);
        clearCooldown(email);
        return pending;
    }

    private static String hashOtp(String normalizedEmail, String otpCode) {
        return JwtUtils.sha256Hex(normalizedEmail + ":" + otpCode);
    }

    private void savePending(String email, PendingRegistration pending) {
        String key = KEY_PENDING_PREFIX + email;
        try {
            String json = objectMapper.writeValueAsString(pending);
            if (redisTemplate != null) {
                redisTemplate.opsForValue().set(key, json, Duration.ofSeconds(otpTtlSeconds));
                return;
            }
            fallbackStore.put(key, new FallbackEntry(json, System.currentTimeMillis() + otpTtlSeconds * 1000L));
        } catch (Exception ex) {
            log.warn("[OTP] Redis write failed, falling back to local cache: {}", ex.getMessage());
            try {
                String json = objectMapper.writeValueAsString(pending);
                fallbackStore.put(key, new FallbackEntry(json, System.currentTimeMillis() + otpTtlSeconds * 1000L));
            } catch (Exception ignored) {
                throw new BadRequestException("Không thể lưu phiên xác thực OTP");
            }
        }
    }

    private PendingRegistration loadPending(String email) {
        String key = KEY_PENDING_PREFIX + email;
        String json = null;
        if (redisTemplate != null) {
            try {
                json = redisTemplate.opsForValue().get(key);
            } catch (Exception ex) {
                log.warn("[OTP] Redis read failed, checking local fallback: {}", ex.getMessage());
            }
        }
        if (json == null) {
            FallbackEntry entry = fallbackStore.get(key);
            if (entry != null) {
                if (System.currentTimeMillis() <= entry.expiresAtMs()) {
                    json = entry.value();
                } else {
                    fallbackStore.remove(key);
                }
            }
        }
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, PendingRegistration.class);
        } catch (Exception ex) {
            log.warn("[OTP] Failed to deserialize pending registration: {}", ex.getMessage());
            return null;
        }
    }

    private void deletePending(String email) {
        String key = KEY_PENDING_PREFIX + email;
        fallbackStore.remove(key);
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(key);
            } catch (Exception ignored) {
            }
        }
    }

    private boolean isCooldownActive(String email) {
        String key = KEY_COOLDOWN_PREFIX + email;
        if (redisTemplate != null) {
            try {
                return Boolean.TRUE.equals(redisTemplate.hasKey(key));
            } catch (Exception ignored) {
            }
        }
        FallbackEntry entry = fallbackStore.get(key);
        if (entry != null && System.currentTimeMillis() <= entry.expiresAtMs()) {
            return true;
        }
        fallbackStore.remove(key);
        return false;
    }

    private void setCooldown(String email) {
        String key = KEY_COOLDOWN_PREFIX + email;
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(key, "1", Duration.ofSeconds(resendCooldownSeconds));
                return;
            } catch (Exception ignored) {
            }
        }
        fallbackStore.put(key, new FallbackEntry("1", System.currentTimeMillis() + resendCooldownSeconds * 1000L));
    }

    private void clearCooldown(String email) {
        String key = KEY_COOLDOWN_PREFIX + email;
        fallbackStore.remove(key);
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(key);
            } catch (Exception ignored) {
            }
        }
    }

    private long getHourlySendCount(String email) {
        String key = KEY_RATE_PREFIX + email;
        if (redisTemplate != null) {
            try {
                String raw = redisTemplate.opsForValue().get(key);
                return raw != null ? Long.parseLong(raw) : 0L;
            } catch (Exception ignored) {
            }
        }
        FallbackEntry entry = fallbackStore.get(key);
        if (entry != null && System.currentTimeMillis() <= entry.expiresAtMs()) {
            try {
                return Long.parseLong(entry.value());
            } catch (NumberFormatException ignored) {
            }
        }
        return 0L;
    }

    private void incrementHourlySendCount(String email) {
        String key = KEY_RATE_PREFIX + email;
        if (redisTemplate != null) {
            try {
                Long next = redisTemplate.opsForValue().increment(key);
                if (next != null && next == 1L) {
                    redisTemplate.expire(key, Duration.ofHours(1));
                }
                return;
            } catch (Exception ignored) {
            }
        }
        long next = getHourlySendCount(email) + 1L;
        fallbackStore.put(key, new FallbackEntry(String.valueOf(next), System.currentTimeMillis() + 3_600_000L));
    }

    private record FallbackEntry(String value, long expiresAtMs) {}

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PendingRegistration {
        private String username;
        private String email;
        private String fullName;
        private String passwordHash;
        private BigDecimal weightKg;
        private String otpHash;
        private int attempts;
    }
}
