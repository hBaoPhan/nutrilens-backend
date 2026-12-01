package com.nutrilens.auth.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.nutrilens.auth.dto.ActiveSessionResponseDTO;
import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.LoginAuditLogResponseDTO;
import com.nutrilens.auth.security.ClientMetadataExtractor;
import com.nutrilens.auth.service.impl.LoginAuditService;
import com.nutrilens.common.exception.GlobalExceptionHandler;
import com.nutrilens.common.security.SecurityHeaderUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AdminAuthAuditControllerTest {

    @Mock
    private LoginAuditService loginAuditService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        AdminAuthAuditController controller = new AdminAuthAuditController(loginAuditService);
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    @Test
    void loginHistory_blocksRegularUserAndNutritionistWith403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/auth/login-history")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, SecurityHeaderUtils.ROLE_USER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(get("/api/v1/admin/auth/login-history")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, SecurityHeaderUtils.ROLE_NUTRITIONIST))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void loginHistory_allowsAdminAndReturnsAuditPage() throws Exception {
        LoginAuditLogResponseDTO item = LoginAuditLogResponseDTO.builder()
                .id(1L)
                .userId(2L)
                .username("baophan")
                .eventType("LOGIN_SUCCESS")
                .ipAddress("203.162.4.190")
                .deviceName("Chrome on Windows 10/11")
                .platform("WEB")
                .loggedAt(LocalDateTime.of(2026, 12, 1, 18, 30, 0))
                .build();
        when(loginAuditService.getLoginHistory("baophan", "LOGIN_SUCCESS", 0, 20))
                .thenReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/v1/admin/auth/login-history")
                        .param("username", "baophan")
                        .param("eventType", "LOGIN_SUCCESS")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, SecurityHeaderUtils.ROLE_ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].username").value("baophan"))
                .andExpect(jsonPath("$.content[0].ipAddress").value("203.162.4.190"))
                .andExpect(jsonPath("$.content[0].deviceName").value("Chrome on Windows 10/11"))
                .andExpect(jsonPath("$.content[0].platform").value("WEB"));
    }

    @Test
    void sessions_blocksRegularUserAndAllowsAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/admin/auth/sessions")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, SecurityHeaderUtils.ROLE_USER))
                .andExpect(status().isForbidden());

        ActiveSessionResponseDTO session = ActiveSessionResponseDTO.builder()
                .sessionId(99L)
                .userId(2L)
                .username("baophan")
                .ipAddress("14.232.10.5")
                .deviceName("Pixel 8 Pro (Android 14)")
                .platform("ANDROID")
                .build();
        when(loginAuditService.getActiveSessions(null)).thenReturn(List.of(session));

        mockMvc.perform(get("/api/v1/admin/auth/sessions")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, SecurityHeaderUtils.ROLE_ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sessionId").value(99))
                .andExpect(jsonPath("$[0].deviceName").value("Pixel 8 Pro (Android 14)"));
    }

    @Test
    void revokeSession_blocksRegularUserAndAllowsAdmin() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/auth/sessions/99")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, SecurityHeaderUtils.ROLE_USER))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/admin/auth/sessions/99")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "admin")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, SecurityHeaderUtils.ROLE_ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.sessionId").value(99));

        verify(loginAuditService).revokeSessionById(eq(99L), eq("admin"), any(ClientRequestMetadata.class));
    }

    @Test
    void clientMetadataExtractor_parsesForwardedIpExplicitHeadersUserAgentAndSanitizesCrlf() {
        MockHttpServletRequest proxyReq = new MockHttpServletRequest();
        proxyReq.addHeader("X-Forwarded-For", "203.162.4.190, 172.18.0.10");
        proxyReq.addHeader("X-Device-Name", "Galaxy S24\r\nFAKE_LOG");
        proxyReq.addHeader("X-Device-Platform", "android");
        proxyReq.addHeader("User-Agent", "UnityPlayer/2022.3");

        ClientRequestMetadata mobileMeta = ClientMetadataExtractor.extract(proxyReq);
        assertEquals("203.162.4.190", mobileMeta.getIpAddress());
        assertEquals("ANDROID", mobileMeta.getPlatform());
        assertFalse(mobileMeta.getDeviceName().contains("\r"));
        assertFalse(mobileMeta.getDeviceName().contains("\n"));

        MockHttpServletRequest webReq = new MockHttpServletRequest();
        webReq.addHeader("X-Real-IP", "14.232.10.5");
        webReq.addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36");

        ClientRequestMetadata webMeta = ClientMetadataExtractor.extract(webReq);
        assertEquals("14.232.10.5", webMeta.getIpAddress());
        assertEquals("WEB", webMeta.getPlatform());
        assertEquals("Chrome on Windows 10/11", webMeta.getDeviceName());
    }
}
