package com.nutrilens.meal.service;

import com.nutrilens.meal.dto.AdminSystemStatsResponseDTO;
import com.nutrilens.meal.dto.CreateMealLogRequestDTO;
import com.nutrilens.meal.dto.MealLogResponseDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;

public interface MealLogService {
    List<MealLogResponseDTO> getRecentMealLogs(Long userId, String username);
    Page<MealLogResponseDTO> getRecentMealLogs(Long userId, String username, Pageable pageable);
    List<MealLogResponseDTO> getFilteredMealLogs(String username, String date, String mealType);
    Page<MealLogResponseDTO> getFilteredMealLogs(String username, String date, String mealType, Pageable pageable);
    MealLogResponseDTO getMealLogById(Long id);
    MealLogResponseDTO createMealLog(CreateMealLogRequestDTO request);
    BigDecimal getTodayCalories(String username);
    AdminSystemStatsResponseDTO getAdminSystemStats();
}
