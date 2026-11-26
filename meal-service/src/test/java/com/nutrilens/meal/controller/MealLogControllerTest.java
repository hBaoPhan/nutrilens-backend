package com.nutrilens.meal.controller;

import com.nutrilens.common.exception.GlobalExceptionHandler;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.dto.AdminSystemStatsResponseDTO;
import com.nutrilens.meal.dto.MealLogResponseDTO;
import com.nutrilens.meal.service.MealLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class MealLogControllerTest {

    @Mock
    private MealLogService mealLogService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        MealLogController controller = new MealLogController(mealLogService);
        ReflectionTestUtils.setField(controller, "internalServiceToken", "internal-token-123");
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void getMealLogs_blocksRegularUserQueryingOtherUsername() throws Exception {
        mockMvc.perform(get("/api/v1/nutrition/meal-logs")
                        .param("username", "admin")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void getMealLogs_scopesRegularUserToOwnLogs() throws Exception {
        when(mealLogService.getFilteredMealLogs("baophan", null, null))
                .thenReturn(List.of(MealLogResponseDTO.builder().id(1L).username("baophan").build()));

        mockMvc.perform(get("/api/v1/nutrition/meal-logs")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "1"))
                .andExpect(jsonPath("$[0].username").value("baophan"));

        verify(mealLogService).getFilteredMealLogs("baophan", null, null);
    }

    @Test
    void getMealLogById_blocksNonOwner() throws Exception {
        when(mealLogService.getMealLogById(99L))
                .thenReturn(MealLogResponseDTO.builder().id(99L).username("admin").build());

        mockMvc.perform(get("/api/v1/nutrition/meal-logs/99")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void createMealLog_blocksForgingOtherUserInBody() throws Exception {
        String body = """
                {
                  "username": "admin",
                  "mealType": "LUNCH",
                  "totalKcal": 500,
                  "items": [{"foodCode": "PHO_BO", "rawVolumeCm3": 300, "calculatedKcal": 500}]
                }
                """;
        mockMvc.perform(post("/api/v1/nutrition/meal-logs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ID, "2")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void getAdminStats_enforcesAdminRole() throws Exception {
        mockMvc.perform(get("/api/v1/admin/stats")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden());

        when(mealLogService.getAdminSystemStats()).thenReturn(AdminSystemStatsResponseDTO.builder()
                .totalFoods(30).totalMealLogs(8).totalUsers(4).totalTips(10)
                .averageKcalPerMeal(BigDecimal.valueOf(620.0)).springBootStatus("UP").build());

        mockMvc.perform(get("/api/v1/admin/stats")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalFoods").value(30))
                .andExpect(jsonPath("$.totalUsers").value(4));
    }
}
