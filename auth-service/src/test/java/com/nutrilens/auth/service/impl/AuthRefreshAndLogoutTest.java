package com.nutrilens.auth.service.impl;

import com.nutrilens.auth.dto.AuthResponseDTO;
import com.nutrilens.auth.dto.ChangePasswordRequestDTO;
import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.LoginRequestDTO;
import com.nutrilens.auth.dto.LogoutRequestDTO;
import com.nutrilens.auth.dto.RefreshTokenRequestDTO;
import com.nutrilens.auth.entity.RefreshToken;
import com.nutrilens.auth.entity.User;
import com.nutrilens.auth.repository.RefreshTokenRepository;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.auth.security.JwtTokenProvider;
import com.nutrilens.auth.security.TokenBlacklistService;
import com.nutrilens.common.exception.BadRequestException;
import com.nutrilens.common.exception.UnauthorizedException;
import com.nutrilens.common.security.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthRefreshAndLogoutTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-at-least-32-bytes-long-0123456789";

    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private TokenBlacklistService tokenBlacklistService;
    @Mock
    private LoginAuditService loginAuditService;

    private JwtTokenProvider jwtTokenProvider;
    private AuthServiceImpl authService;
    private User sampleUser;

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider(TEST_SECRET, 3600_000L, 2592000_000L);
        authService = new AuthServiceImpl(
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtTokenProvider,
                tokenBlacklistService
        );
        ReflectionTestUtils.setField(authService, "loginAuditService", loginAuditService);
        sampleUser = User.builder()
                .id(2L)
                .username("baophan")
                .email("bao@nutrilens.ai")
                .passwordHash("encoded-hash")
                .fullName("Bao Phan")
                .role("ROLE_USER")
                .weightKg(new BigDecimal("65.00"))
                .heightCm(new BigDecimal("170.00"))
                .dailyCalorieGoal(2000)
                .isActive(true)
                .build();
    }

    @Test
    void login_issuesAccessJwtWithJtiHashedRefreshTokenAndRecordsAuditMetadata() {
        when(userRepository.findByUsername("baophan")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("secret", "encoded-hash")).thenReturn(true);
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        ClientRequestMetadata meta = ClientRequestMetadata.builder()
                .ipAddress("203.162.4.190")
                .deviceName("Samsung SM-S918B (Android 14)")
                .platform("ANDROID")
                .userAgent("UnityPlayer/2022.3")
                .build();

        AuthResponseDTO resp = authService.login(new LoginRequestDTO("baophan", "secret"), meta);

        assertNotNull(resp.getToken());
        assertNotNull(resp.getRefreshToken());
        assertNotNull(jwtTokenProvider.extractAllClaims(resp.getToken()).getId());

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        String expectedJti = jwtTokenProvider.extractAllClaims(resp.getToken()).getId();
        assertEquals(JwtUtils.sha256Hex(resp.getRefreshToken()), captor.getValue().getTokenHash());
        assertNotEquals(resp.getRefreshToken(), captor.getValue().getTokenHash());
        assertFalse(captor.getValue().getRevoked());
        assertEquals("203.162.4.190", captor.getValue().getIpAddress());
        assertEquals("Samsung SM-S918B (Android 14)", captor.getValue().getDeviceName());
        assertEquals("ANDROID", captor.getValue().getPlatform());
        assertEquals(expectedJti, captor.getValue().getAccessTokenJti());
        assertNotNull(captor.getValue().getAccessTokenExpiresAt());

        verify(loginAuditService).recordEvent(eq(2L), eq("baophan"), eq("LOGIN_SUCCESS"), eq(meta), isNull());
    }

    @Test
    void login_withWrongPassword_recordsFailedLoginAuditEvent() {
        when(userRepository.findByUsername("baophan")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("wrong", "encoded-hash")).thenReturn(false);

        ClientRequestMetadata meta = ClientRequestMetadata.builder()
                .ipAddress("198.51.100.22")
                .deviceName("Chrome on Windows 10/11")
                .platform("WEB")
                .build();

        assertThrows(UnauthorizedException.class,
                () -> authService.login(new LoginRequestDTO("baophan", "wrong"), meta));
        verify(loginAuditService).recordEvent(eq(2L), eq("baophan"), eq("LOGIN_FAILED"), eq(meta), eq("Invalid password credentials"));
    }

    @Test
    void refreshToken_rotatesValidTokenAndIssuesNewPair() {
        String rawOld = "old-refresh-token-value";
        RefreshToken existing = RefreshToken.builder()
                .id(10L)
                .userId(2L)
                .tokenHash(JwtUtils.sha256Hex(rawOld))
                .expiresAt(LocalDateTime.now().plusDays(10))
                .revoked(false)
                .build();

        when(refreshTokenRepository.findByTokenHash(existing.getTokenHash())).thenReturn(Optional.of(existing));
        when(userRepository.findById(2L)).thenReturn(Optional.of(sampleUser));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponseDTO resp = authService.refreshToken(new RefreshTokenRequestDTO(rawOld));

        assertTrue(existing.getRevoked());
        assertNotNull(resp.getToken());
        assertNotNull(resp.getRefreshToken());
        assertNotEquals(rawOld, resp.getRefreshToken());
        verify(loginAuditService).recordEvent(eq(2L), eq("baophan"), eq("REFRESH_SUCCESS"), any(ClientRequestMetadata.class), isNull());
    }

    @Test
    void refreshToken_whenRevokedTokenReplayed_revokesAllUserSessions() {
        String rawStolen = "stolen-replayed-token";
        RefreshToken revoked = RefreshToken.builder()
                .id(11L)
                .userId(2L)
                .tokenHash(JwtUtils.sha256Hex(rawStolen))
                .expiresAt(LocalDateTime.now().plusDays(10))
                .revoked(true)
                .build();

        when(refreshTokenRepository.findByTokenHash(revoked.getTokenHash())).thenReturn(Optional.of(revoked));
        RefreshToken activeWeb = RefreshToken.builder()
                .id(12L).userId(2L).accessTokenJti("jti-web").accessTokenExpiresAt(LocalDateTime.now().plusHours(12)).revoked(false).build();
        when(refreshTokenRepository.findByUserIdAndRevokedFalse(2L)).thenReturn(java.util.List.of(activeWeb));

        assertThrows(UnauthorizedException.class,
                () -> authService.refreshToken(new RefreshTokenRequestDTO(rawStolen)));
        verify(tokenBlacklistService).blacklistRefreshTokens(java.util.List.of(activeWeb));
        verify(refreshTokenRepository).revokeAllActiveByUserId(2L);
        verify(loginAuditService).recordEvent(eq(2L), eq("user#2"), eq("REFRESH_REPLAY_DETECTED"), any(ClientRequestMetadata.class), anyString());
    }

    @Test
    void logout_blacklistsAccessTokenAndRevokesRefreshToken() {
        String rawRefresh = "active-refresh-token";
        RefreshToken stored = RefreshToken.builder()
                .id(12L)
                .userId(2L)
                .tokenHash(JwtUtils.sha256Hex(rawRefresh))
                .expiresAt(LocalDateTime.now().plusDays(5))
                .revoked(false)
                .build();
        when(refreshTokenRepository.findByTokenHash(stored.getTokenHash())).thenReturn(Optional.of(stored));

        authService.logout("baophan", "Bearer some.jwt.token", new LogoutRequestDTO(rawRefresh));

        verify(tokenBlacklistService).blacklistAccessToken("Bearer some.jwt.token");
        assertTrue(stored.getRevoked());
        verify(refreshTokenRepository).save(stored);
        verify(loginAuditService).recordEvent(eq(2L), eq("baophan"), eq("LOGOUT"), any(ClientRequestMetadata.class), isNull());
    }

    @Test
    void changePassword_revokesAllActiveRefreshTokensAndRecordsAuditEvent() {
        when(userRepository.findByUsername("baophan")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("oldSecret1", "encoded-hash")).thenReturn(true);
        when(passwordEncoder.matches("newSecret2", "encoded-hash")).thenReturn(false);
        when(passwordEncoder.encode("newSecret2")).thenReturn("new-encoded-hash");
        RefreshToken webSession = RefreshToken.builder()
                .id(20L).userId(2L).platform("WEB").accessTokenJti("jti-web").accessTokenExpiresAt(LocalDateTime.now().plusHours(10)).revoked(false).build();
        RefreshToken appSession = RefreshToken.builder()
                .id(21L).userId(2L).platform("ANDROID").accessTokenJti("jti-app").accessTokenExpiresAt(LocalDateTime.now().plusHours(10)).revoked(false).build();
        when(refreshTokenRepository.findByUserIdAndRevokedFalse(2L)).thenReturn(java.util.List.of(webSession, appSession));

        ClientRequestMetadata meta = ClientRequestMetadata.builder()
                .ipAddress("14.232.10.55")
                .deviceName("Chrome on Windows 10/11")
                .platform("WEB")
                .build();

        authService.changePassword("baophan", new ChangePasswordRequestDTO("oldSecret1", "newSecret2"), meta);

        assertEquals("new-encoded-hash", sampleUser.getPasswordHash());
        verify(userRepository).save(sampleUser);
        verify(tokenBlacklistService).blacklistRefreshTokens(java.util.List.of(webSession, appSession));
        verify(refreshTokenRepository).revokeAllActiveByUserId(2L);
        verify(loginAuditService).recordEvent(eq(2L), eq("baophan"), eq("PASSWORD_CHANGED"), eq(meta), isNull());
    }

    @Test
    void changePassword_withWrongCurrentPassword_recordsFailedAuditAndDoesNotRevokeTokens() {
        when(userRepository.findByUsername("baophan")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("wrongCurrent", "encoded-hash")).thenReturn(false);

        ClientRequestMetadata meta = ClientRequestMetadata.builder()
                .ipAddress("198.51.100.44")
                .deviceName("Chrome on Windows 10/11")
                .platform("WEB")
                .build();

        assertThrows(BadRequestException.class,
                () -> authService.changePassword("baophan", new ChangePasswordRequestDTO("wrongCurrent", "newSecret2"), meta));

        verify(refreshTokenRepository, never()).revokeAllActiveByUserId(anyLong());
        verify(loginAuditService).recordEvent(eq(2L), eq("baophan"), eq("PASSWORD_CHANGE_FAILED"), eq(meta), eq("Invalid current password"));
    }
}
