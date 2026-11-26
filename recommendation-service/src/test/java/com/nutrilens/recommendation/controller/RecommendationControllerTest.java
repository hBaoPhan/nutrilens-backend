package com.nutrilens.recommendation.controller;

import com.nutrilens.common.exception.GlobalExceptionHandler;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.recommendation.dto.MealRecommendationResponseDTO;
import com.nutrilens.recommendation.service.MealRecommendationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class RecommendationControllerTest {

    @Mock
    private MealRecommendationService mealRecommendationService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new RecommendationController(mealRecommendationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void getNextMealRecommendation_blocksIdorForRegularUser() throws Exception {
        mockMvc.perform(get("/api/v1/nutrition/recommendations/next-meal")
                        .param("username", "admin")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void getNextMealRecommendation_succeedsForAuthenticatedUser() throws Exception {
        when(mealRecommendationService.getNextMealRecommendation("baophan"))
                .thenReturn(MealRecommendationResponseDTO.builder()
                        .username("baophan")
                        .recommendedDish("Phở Bò")
                        .build());

        mockMvc.perform(get("/api/v1/nutrition/recommendations/next-meal")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("baophan"))
                .andExpect(jsonPath("$.recommendedDish").value("Phở Bò"));
    }
}
