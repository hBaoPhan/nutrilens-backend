package com.nutrilens.auth.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutrilens.auth.dto.OtpRequestResponseDTO;
import com.nutrilens.auth.dto.RegisterRequestDTO;
import com.nutrilens.auth.event.AuthKafkaEventPublisher;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.common.event.EmailNotificationEvent;
import com.nutrilens.common.exception.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RegistrationOtpServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private BrevoEmailService brevoEmailService;

    private RegistrationOtpService otpService;

    @BeforeEach
    void setUp() {
        otpService = new RegistrationOtpService(
                userRepository,
                new BCryptPasswordEncoder(),
                brevoEmailService,
                new ObjectMapper()
        );
    }

    @Test
    void requestAndVerifyOtp_succeedsOnceEnforcesCooldownAndSingleUse() {
        when(userRepository.existsByUsername("newuser")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("newuser@example.com")).thenReturn(false);

        RegisterRequestDTO req = RegisterRequestDTO.builder()
                .username("newuser")
                .email("NewUser@example.com")
                .fullName("Nguyễn Văn A")
                .password("Secret123!")
                .weightKg(new BigDecimal("68.00"))
                .build();

        OtpRequestResponseDTO resp = otpService.requestOtp(req);
        assertTrue(resp.getSuccess());
        assertEquals("newuser@example.com", resp.getEmail());

        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(brevoEmailService, times(1))
                .sendRegistrationOtpEmail(eq("newuser@example.com"), eq("Nguyễn Văn A"), otpCaptor.capture(), anyInt());

        String capturedOtp = otpCaptor.getValue();
        assertTrue(capturedOtp.matches("^\\d{6}$"));

        // Immediate resend blocked by 60s cooldown
        assertThrows(BadRequestException.class, () -> otpService.requestOtp(req));

        // Wrong OTP rejected
        assertThrows(BadRequestException.class, () -> otpService.verifyAndConsumeOtp("newuser@example.com", "000000"));

        // Correct OTP succeeds & returns BCrypt-encoded password
        RegistrationOtpService.PendingRegistration pending =
                otpService.verifyAndConsumeOtp("newuser@example.com", capturedOtp);
        assertEquals("newuser", pending.getUsername());
        assertNotEquals("Secret123!", pending.getPasswordHash());

        // Single-use: second verify with same OTP fails
        assertThrows(BadRequestException.class,
                () -> otpService.verifyAndConsumeOtp("newuser@example.com", capturedOtp));
    }

    @Test
    void verifyOtp_invalidatesAfterFiveWrongAttempts() {
        when(userRepository.existsByUsername("brute")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("brute@example.com")).thenReturn(false);

        RegisterRequestDTO req = RegisterRequestDTO.builder()
                .username("brute")
                .email("brute@example.com")
                .fullName("Brute Test")
                .password("Secret123!")
                .build();

        otpService.requestOtp(req);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(brevoEmailService).sendRegistrationOtpEmail(anyString(), anyString(), otpCaptor.capture(), anyInt());
        String realOtp = otpCaptor.getValue();
        String wrongOtp = realOtp.equals("111111") ? "222222" : "111111";

        for (int i = 0; i < 5; i++) {
            assertThrows(BadRequestException.class, () -> otpService.verifyAndConsumeOtp("brute@example.com", wrongOtp));
        }

        // Even real OTP is now invalidated
        assertThrows(BadRequestException.class, () -> otpService.verifyAndConsumeOtp("brute@example.com", realOtp));
    }

    @Test
    void requestOtp_asyncKafkaMode_neverIncludesPlaintextOtpInKafkaPayload() {
        AuthKafkaEventPublisher publisher = mock(AuthKafkaEventPublisher.class);
        when(userRepository.existsByUsername("asyncuser")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("async@example.com")).thenReturn(false);
        when(brevoEmailService.isConfigured()).thenReturn(true);
        when(publisher.publishEmailNow(any(EmailNotificationEvent.class))).thenReturn(true);

        otpService.setAuthKafkaEventPublisher(publisher);
        otpService.setAsyncEmailEnabled(true);

        RegisterRequestDTO req = RegisterRequestDTO.builder()
                .username("asyncuser")
                .email("async@example.com")
                .fullName("Async User")
                .password("Secret123!")
                .build();

        OtpRequestResponseDTO resp = otpService.requestOtp(req);
        assertTrue(resp.getSuccess());
        assertTrue(Boolean.TRUE.equals(resp.getQueued()));

        ArgumentCaptor<EmailNotificationEvent> captor = ArgumentCaptor.forClass(EmailNotificationEvent.class);
        verify(publisher, times(1)).publishEmailNow(captor.capture());
        verify(brevoEmailService, never()).sendRegistrationOtpEmail(any(), any(), any(), anyInt());

        EmailNotificationEvent event = captor.getValue();
        assertEquals(EmailNotificationEvent.TYPE_REGISTER_OTP, event.getNotificationType());
        assertNotNull(event.getEphemeralDispatchKey());

        // Plaintext OTP exists ONLY in ephemeral Redis/fallback slot, never inside Kafka templateData
        String ephemeralOtp = otpService.readEphemeralOtp(event.getEphemeralDispatchKey());
        assertNotNull(ephemeralOtp);
        assertTrue(ephemeralOtp.matches("^\\d{6}$"));
        assertFalse(event.getTemplateData().values().contains(ephemeralOtp));

        // Consumer reads OTP and verifies cleanly
        RegistrationOtpService.PendingRegistration pending =
                otpService.verifyAndConsumeOtp("async@example.com", ephemeralOtp);
        assertEquals("asyncuser", pending.getUsername());
    }
}
