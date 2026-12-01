package com.nutrilens.auth.controller;

import com.nutrilens.auth.dto.AuthResponseDTO;
import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.LoginRequestDTO;
import com.nutrilens.auth.service.AuthService;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.exception.GlobalExceptionHandler;
import com.nutrilens.common.exception.UnauthorizedException;
import com.nutrilens.common.security.SecurityHeaderUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AuthControllerSecurityTest {

    private static final String INTERNAL_SECRET = "test-internal-secret-token";

    @Mock
    private AuthService authService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        AuthController controller = new AuthController(authService);
        ReflectionTestUtils.setField(controller, "internalServiceToken", INTERNAL_SECRET);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void getProfile_blocksIdorAttemptFromRegularUser() throws Exception {
        mockMvc.perform(get("/api/v1/auth/profile")
                        .param("username", "admin")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void getProfile_allowsSelfQueryForRegularUser() throws Exception {
        when(authService.getCurrentUser("baophan"))
                .thenReturn(AuthResponseDTO.builder().username("baophan").role("ROLE_USER").build());

        mockMvc.perform(get("/api/v1/auth/profile")
                        .param("username", "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("baophan"));
    }

    @Test
    void internalEndpoint_rejectsMissingInternalTokenAndAllowsValidToken() throws Exception {
        mockMvc.perform(get("/api/v1/auth/internal/users/baophan"))
                .andExpect(status().isForbidden());

        when(authService.getUserSummary("baophan"))
                .thenReturn(UserSummaryDTO.builder().id(2L).username("baophan").build());

        mockMvc.perform(get("/api/v1/auth/internal/users/baophan")
                        .header(SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, INTERNAL_SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("baophan"));
    }

    @Test
    void login_withInvalidCredentials_returns401JsonEnvelope() throws Exception {
        when(authService.login(any(LoginRequestDTO.class), any(ClientRequestMetadata.class)))
                .thenThrow(new UnauthorizedException("Invalid password credentials"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"baophan\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid password credentials"));
    }

    @Test
    void updateAccountInfo_validatesEmailAndUpdatesSelf() throws Exception {
        when(authService.updateAccountInfo(eq("baophan"), any()))
                .thenReturn(AuthResponseDTO.builder()
                        .username("baophan")
                        .fullName("Bao Phan Updated")
                        .email("new@nutrilen.app")
                        .build());

        mockMvc.perform(put("/api/v1/auth/account")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Bao Phan Updated\",\"email\":\"new@nutrilen.app\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Bao Phan Updated"))
                .andExpect(jsonPath("$.email").value("new@nutrilen.app"));

        mockMvc.perform(put("/api/v1/auth/account")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Bao\",\"email\":\"invalid-email\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void changePassword_validatesMinLengthAndInvokesService() throws Exception {
        mockMvc.perform(put("/api/v1/auth/change-password")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"oldPass1\",\"newPassword\":\"newPass123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(authService).changePassword(eq("baophan"), any());

        mockMvc.perform(put("/api/v1/auth/change-password")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"oldPass1\",\"newPassword\":\"123\"}"))
                .andExpect(status().isBadRequest());
    }
}
