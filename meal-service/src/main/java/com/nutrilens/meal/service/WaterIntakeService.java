package com.nutrilens.meal.service;

import com.nutrilens.meal.dto.AddWaterIntakeRequestDTO;
import com.nutrilens.meal.dto.WaterIntakeResponseDTO;

import java.util.List;

public interface WaterIntakeService {
    WaterIntakeResponseDTO getTodayWaterIntake(String username, Integer fallbackGoalMl);
    List<WaterIntakeResponseDTO> getWaterIntakeHistory(String username, int days);
    WaterIntakeResponseDTO addWaterIntake(Long userId, String username, AddWaterIntakeRequestDTO request);
    WaterIntakeResponseDTO resetTodayWaterIntake(Long userId, String username, Integer fallbackGoalMl);
}
