package com.nutrilens.auth.service.impl;

import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.UpdateUserStatusRequestDTO;
import com.nutrilens.auth.entity.RefreshToken;
import com.nutrilens.auth.entity.User;
import com.nutrilens.auth.repository.LoginAuditLogRepository;
import com.nutrilens.auth.repository.RefreshTokenRepository;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.auth.security.JwtTokenProvider;
import com.nutrilens.auth.security.TokenBlacklistService;
import com.nutrilens.common.security.JwtUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SessionBlacklistIsolationTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-at-least-32-bytes-long-0123456789";

    @Mock
    private LoginAuditLogRepository loginAuditLogRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private TokenBlacklistService mockBlacklistService;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    @Test
    void revokeSingleWebSession_blacklistsOnlyWebAccessJwtAndLeavesAppUntouched() {
        LoginAuditService auditService = new LoginAuditService(loginAuditLogRepository, refreshTokenRepository, userRepository);
        ReflectionTestUtils.setField(auditService, "tokenBlacklistService", mockBlacklistService);

        LocalDateTime webExp = LocalDateTime.now().plusHours(12);
        RefreshToken webSession = RefreshToken.builder()
                .id(101L)
                .userId(2L)
                .platform("WEB")
                .deviceName("Chrome on Windows 10/11")
                .accessTokenJti("jti-web-only")
                .accessTokenExpiresAt(webExp)
                .revoked(false)
                .build();

        when(refreshTokenRepository.findById(101L)).thenReturn(Optional.of(webSession));
        when(userRepository.findById(2L)).thenReturn(Optional.of(User.builder().id(2L).username("baophan").build()));

        auditService.revokeSessionById(101L, "admin", ClientRequestMetadata.unknown());

        assertTrue(webSession.getRevoked());
        verify(refreshTokenRepository).save(webSession);
        verify(mockBlacklistService, times(1)).blacklistByJti("jti-web-only", webExp);
        verify(refreshTokenRepository, never()).revokeAllActiveByUserId(anyLong());
    }

    @Test
    void adminLockUser_blacklistsAllDevicesAndRevokesAllRefreshTokens() {
        AdminUserServiceImpl adminUserService = new AdminUserServiceImpl(userRepository, refreshTokenRepository);
        ReflectionTestUtils.setField(adminUserService, "tokenBlacklistService", mockBlacklistService);

        User target = User.builder().id(2L).username("baophan").role("ROLE_USER").isActive(true).build();
        RefreshToken webSession = RefreshToken.builder()
                .id(101L).userId(2L).platform("WEB").accessTokenJti("jti-web").accessTokenExpiresAt(LocalDateTime.now().plusHours(8)).revoked(false).build();
        RefreshToken appSession = RefreshToken.builder()
                .id(102L).userId(2L).platform("ANDROID").accessTokenJti("jti-app").accessTokenExpiresAt(LocalDateTime.now().plusHours(8)).revoked(false).build();

        when(userRepository.findById(2L)).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(refreshTokenRepository.findByUserIdAndRevokedFalse(2L)).thenReturn(List.of(webSession, appSession));
        when(refreshTokenRepository.revokeAllActiveByUserId(2L)).thenReturn(2);

        adminUserService.updateUserStatus(2L, new UpdateUserStatusRequestDTO(false, "Security lock"), "admin");

        verify(mockBlacklistService).blacklistRefreshTokens(List.of(webSession, appSession));
        verify(refreshTokenRepository).revokeAllActiveByUserId(2L);
    }

    @Test
    void tokenBlacklistService_writesRemainingTtlToRedisAndSkipsExpiredJti() {
        JwtTokenProvider provider = new JwtTokenProvider(TEST_SECRET, 3600_000L, 2592000_000L);
        TokenBlacklistService realBlacklist = new TokenBlacklistService(provider, stringRedisTemplate);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);

        realBlacklist.blacklistByJti("jti-active-1", LocalDateTime.now().plusMinutes(30));

        ArgumentCaptor<Duration> ttlCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(valueOperations).set(eq(JwtUtils.REDIS_BLACKLIST_PREFIX + "jti-active-1"), eq("revoked"), ttlCaptor.capture());
        assertTrue(ttlCaptor.getValue().toMinutes() >= 29 && ttlCaptor.getValue().toMinutes() <= 30);

        // Already expired token -> must not touch Redis
        realBlacklist.blacklistByJti("jti-expired-2", LocalDateTime.now().minusMinutes(5));
        verify(valueOperations, never()).set(eq(JwtUtils.REDIS_BLACKLIST_PREFIX + "jti-expired-2"), any(), any(Duration.class));
    }
}
