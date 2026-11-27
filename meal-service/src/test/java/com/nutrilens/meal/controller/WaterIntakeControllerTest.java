package com.nutrilens.meal.controller;

import com.nutrilens.common.exception.GlobalExceptionHandler;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.dto.AddWaterIntakeRequestDTO;
import com.nutrilens.meal.dto.WaterIntakeResponseDTO;
import com.nutrilens.meal.service.WaterIntakeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class WaterIntakeControllerTest {

    private static final String INTERNAL_TOKEN = "internal-water-secret";

    @Mock
    private WaterIntakeService waterIntakeService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        WaterIntakeController controller = new WaterIntakeController(waterIntakeService);
        ReflectionTestUtils.setField(controller, "internalServiceToken", INTERNAL_TOKEN);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void getTodayWaterIntake_blocksIdorAndAllowsSelf() throws Exception {
        mockMvc.perform(get("/api/v1/water-logs/today")
                        .param("username", "admin")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isForbidden());

        when(waterIntakeService.getTodayWaterIntake("baophan", 2300))
                .thenReturn(WaterIntakeResponseDTO.builder()
                        .username("baophan")
                        .logDate(LocalDate.of(2026, 11, 27))
                        .amountMl(750)
                        .goalMl(2300)
                        .percentage(33)
                        .build());

        mockMvc.perform(get("/api/v1/water-logs/today")
                        .param("goalMl", "2300")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ROLE, "ROLE_USER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountMl").value(750))
                .andExpect(jsonPath("$.percentage").value(33));
    }

    @Test
    void addWaterIntake_validatesPayloadAndUsesAuthenticatedUser() throws Exception {
        mockMvc.perform(post("/api/v1/water-logs/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deltaMl\": 99999}")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ID, "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.deltaMl").exists());

        when(waterIntakeService.addWaterIntake(eq(2L), eq("baophan"), any(AddWaterIntakeRequestDTO.class)))
                .thenReturn(WaterIntakeResponseDTO.builder()
                        .id(1L).userId(2L).username("baophan")
                        .amountMl(500).goalMl(2300).percentage(22)
                        .build());

        mockMvc.perform(post("/api/v1/water-logs/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deltaMl\": 500, \"goalMl\": 2300}")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ID, "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountMl").value(500));
    }

    @Test
    void resetTodayWaterIntake_requiresAuthentication() throws Exception {
        mockMvc.perform(delete("/api/v1/water-logs/today"))
                .andExpect(status().isUnauthorized());

        when(waterIntakeService.resetTodayWaterIntake(2L, "baophan", null))
                .thenReturn(WaterIntakeResponseDTO.builder()
                        .username("baophan").amountMl(0).goalMl(2300).percentage(0).build());

        mockMvc.perform(delete("/api/v1/water-logs/today")
                        .header(SecurityHeaderUtils.HEADER_USER_USERNAME, "baophan")
                        .header(SecurityHeaderUtils.HEADER_USER_ID, "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountMl").value(0));
    }

    @Test
    void internalTodayEndpoint_enforcesInternalToken() throws Exception {
        mockMvc.perform(get("/api/v1/water-logs/internal/today").param("username", "baophan"))
                .andExpect(status().isForbidden());

        when(waterIntakeService.getTodayWaterIntake("baophan", null))
                .thenReturn(WaterIntakeResponseDTO.builder()
                        .username("baophan").amountMl(1200).goalMl(2300).percentage(52).build());

        mockMvc.perform(get("/api/v1/water-logs/internal/today")
                        .param("username", "baophan")
                        .header(SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountMl").value(1200));
    }
}
