package com.nutrilens.nutrition.controller;

import com.nutrilens.common.exception.GlobalExceptionHandler;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.nutrition.dto.AdminFoodRequestDTO;
import com.nutrilens.nutrition.dto.FoodItemResponseDTO;
import com.nutrilens.nutrition.service.AdminFoodService;
import com.nutrilens.nutrition.service.NutritionTipService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AdminFoodAndTipControllerTest {

    @Mock
    private AdminFoodService adminFoodService;
    @Mock
    private NutritionTipService nutritionTipService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new AdminFoodController(adminFoodService),
                        new NutritionTipController(nutritionTipService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void createFood_blocksRegularUserWith403() throws Exception {
        String body = """
                {
                  "foodCode": "SALMON",
                  "displayName": "Cá Hồi Áp Chảo",
                  "densityGramsPerCm3": 1.05,
                  "kcalPer100g": 208
                }
                """;
        mockMvc.perform(post("/api/v1/admin/foods")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void createFood_rejectsNegativeCaloriesWith400ValidationErrors() throws Exception {
        String body = """
                {
                  "foodCode": "SALMON",
                  "displayName": "Cá Hồi",
                  "densityGramsPerCm3": 1.05,
                  "kcalPer100g": -50
                }
                """;
        mockMvc.perform(post("/api/v1/admin/foods")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_ADMIN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.kcalPer100g").exists());
    }

    @Test
    void createFood_succeedsForAdmin() throws Exception {
        when(adminFoodService.createFood(any(AdminFoodRequestDTO.class)))
                .thenReturn(FoodItemResponseDTO.builder().id(100L).foodCode("SALMON").name("Cá Hồi Áp Chảo").build());

        String body = """
                {
                  "foodCode": "SALMON",
                  "displayName": "Cá Hồi Áp Chảo",
                  "densityGramsPerCm3": 1.05,
                  "kcalPer100g": 208
                }
                """;
        mockMvc.perform(post("/api/v1/admin/foods")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_ADMIN"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.foodCode").value("SALMON"));
    }

    @Test
    void deleteTip_blocksRegularUserAndAllowsNutritionist() throws Exception {
        mockMvc.perform(delete("/api/v1/tips/1")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/tips/1")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_NUTRITIONIST"))
                .andExpect(status().isNoContent());
    }
}
