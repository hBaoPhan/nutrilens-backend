package com.nutrilens.auth.event;

import com.nutrilens.auth.entity.User;
import com.nutrilens.auth.repository.LoginAuditLogRepository;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.auth.service.impl.LoginAuditService;
import com.nutrilens.common.event.AuthAuditEvent;
import com.nutrilens.common.event.EmailNotificationEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthAuditConsumerTest {

    @Mock
    private LoginAuditService loginAuditService;
    @Mock
    private LoginAuditLogRepository loginAuditLogRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AuthKafkaEventPublisher publisher;

    private KafkaIdempotencyStore idempotencyStore;
    private AuthAuditConsumer consumer;

    @BeforeEach
    void setUp() {
        idempotencyStore = new KafkaIdempotencyStore();
        consumer = new AuthAuditConsumer(loginAuditService, loginAuditLogRepository, userRepository, idempotencyStore);
        consumer.setAuthKafkaEventPublisher(publisher);
        consumer.setSecurityEmailAlertsEnabled(true);
    }

    @Test
    void onAuthAuditEvent_newDeviceLogin_emitsSecurityAlertAndPersistsIdempotently() {
        when(loginAuditLogRepository.existsByUserIdAndEventTypeIn(eq(7L), anyCollection())).thenReturn(true);
        when(loginAuditLogRepository.existsByUserIdAndDeviceNameAndPlatformAndEventTypeIn(
                eq(7L), eq("iPad Pro"), eq("IOS"), anyCollection())).thenReturn(false);
        when(userRepository.findById(7L)).thenReturn(Optional.of(User.builder()
                .id(7L)
                .username("alice")
                .email("alice@example.com")
                .fullName("Alice Nguyen")
                .build()));

        AuthAuditEvent event = AuthAuditEvent.builder()
                .eventId("audit-evt-1")
                .userId(7L)
                .username("alice")
                .eventType("LOGIN_SUCCESS")
                .deviceName("iPad Pro")
                .platform("IOS")
                .ipAddress("203.0.113.10")
                .loggedAt(LocalDateTime.now())
                .build();

        consumer.onAuthAuditEvent(event);
        // Redelivery ignored
        consumer.onAuthAuditEvent(event);

        verify(loginAuditService, times(1)).persistAuditEvent(event);

        ArgumentCaptor<EmailNotificationEvent> alertCaptor = ArgumentCaptor.forClass(EmailNotificationEvent.class);
        verify(publisher, times(1)).publishEmailNow(alertCaptor.capture());
        assertEquals(EmailNotificationEvent.TYPE_NEW_DEVICE_LOGIN, alertCaptor.getValue().getNotificationType());
        assertEquals("alice@example.com", alertCaptor.getValue().getRecipientEmail());
        assertEquals("iPad Pro", alertCaptor.getValue().getTemplateData().get("deviceName"));
    }

    @Test
    void onAuthAuditEvent_knownDeviceOrFirstLogin_doesNotEmitNewDeviceAlert() {
        when(loginAuditLogRepository.existsByUserIdAndEventTypeIn(eq(9L), anyCollection())).thenReturn(false);

        AuthAuditEvent firstLogin = AuthAuditEvent.builder()
                .eventId("audit-evt-first")
                .userId(9L)
                .username("bob")
                .eventType("LOGIN_SUCCESS")
                .deviceName("iPhone 15")
                .platform("IOS")
                .ipAddress("192.168.1.5")
                .loggedAt(LocalDateTime.now())
                .build();

        consumer.onAuthAuditEvent(firstLogin);

        verify(loginAuditService, times(1)).persistAuditEvent(firstLogin);
        verify(publisher, never()).publishEmailNow(any());
    }
}
