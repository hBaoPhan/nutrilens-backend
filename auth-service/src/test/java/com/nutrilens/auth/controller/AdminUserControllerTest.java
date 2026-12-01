package com.nutrilens.auth.controller;

import com.nutrilens.auth.dto.AdminUserPageResponseDTO;
import com.nutrilens.auth.dto.AdminUserResponseDTO;
import com.nutrilens.auth.dto.UpdateUserRoleRequestDTO;
import com.nutrilens.auth.dto.UpdateUserStatusRequestDTO;
import com.nutrilens.auth.service.AdminUserService;
import com.nutrilens.common.dto.response.UserAnalyticsSummaryDTO;
import com.nutrilens.common.exception.BadRequestException;
import com.nutrilens.common.exception.GlobalExceptionHandler;
import com.nutrilens.common.security.SecurityHeaderUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AdminUserControllerTest {

    private static final String INTERNAL_SECRET = "test-internal-secret-token";

    @Mock
    private AdminUserService adminUserService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        AdminUserController controller = new AdminUserController(adminUserService);
        ReflectionTestUtils.setField(controller, "internalServiceToken", INTERNAL_SECRET);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void getUsers_blocksNonAdminUsersWith403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void getUsers_returnsPaginatedUsersForAdmin() throws Exception {
        AdminUserResponseDTO userDto = AdminUserResponseDTO.builder()
                .id(1L)
                .username("baophan")
                .email("bao@nutrilens.vn")
                .fullName("Phan Hoai Bao")
                .role("ROLE_USER")
                .isActive(true)
                .bmi(new BigDecimal("22.5"))
                .fitnessGoal("MAINTAIN")
                .build();

        AdminUserPageResponseDTO pageDto = AdminUserPageResponseDTO.builder()
                .content(List.of(userDto))
                .page(0)
                .size(20)
                .totalElements(1)
                .totalPages(1)
                .build();

        when(adminUserService.getUsers(eq("bao"), isNull(), eq(true), isNull(), any(Pageable.class)))
                .thenReturn(pageDto);

        mockMvc.perform(get("/api/v1/admin/users")
                        .param("search", "bao")
                        .param("isActive", "true")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "admin")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_ADMIN"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "1"))
                .andExpect(jsonPath("$.content[0].username").value("baophan"))
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());
    }

    @Test
    void updateUserRole_rejectsInvalidRoleWith400() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/2/role")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "admin")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ROLE_SUPERHACKER\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateUserStatus_blocksSelfLockWith400() throws Exception {
        when(adminUserService.updateUserStatus(eq(1L), any(UpdateUserStatusRequestDTO.class), eq("admin")))
                .thenThrow(new BadRequestException("Administrators cannot lock their own account"));

        mockMvc.perform(patch("/api/v1/admin/users/1/status")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "admin")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isActive\":false,\"reason\":\"test\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Administrators cannot lock their own account"));
    }

    @Test
    void internalUserStats_requiresValidInternalToken() throws Exception {
        mockMvc.perform(get("/api/v1/auth/internal/users/stats"))
                .andExpect(status().isForbidden());

        when(adminUserService.getUserAnalyticsSummary(7))
                .thenReturn(UserAnalyticsSummaryDTO.builder().totalUsers(12).activeUsers(10).lockedUsers(2).build());

        mockMvc.perform(get("/api/v1/auth/internal/users/stats")
                        .param("days", "7")
                        .header(SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, INTERNAL_SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(12))
                .andExpect(jsonPath("$.activeUsers").value(10));
    }
}
