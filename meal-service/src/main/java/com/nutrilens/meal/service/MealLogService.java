package com.nutrilens.meal.service;

import com.nutrilens.meal.dto.AdminSystemStatsResponseDTO;
import com.nutrilens.meal.dto.CreateMealLogRequestDTO;
import com.nutrilens.meal.dto.ExternalFoodDiscoveryDTO;
import com.nutrilens.meal.dto.MealLogResponseDTO;
import com.nutrilens.meal.dto.UpdateMealLogRequestDTO;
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
    MealLogResponseDTO updateMealLog(Long id, UpdateMealLogRequestDTO request, String authenticatedUsername, String authenticatedRole);
    void deleteMealLog(Long id, String authenticatedUsername, String authenticatedRole);
    BigDecimal getTodayCalories(String username);
    AdminSystemStatsResponseDTO getAdminSystemStats();
    AdminSystemStatsResponseDTO getAdminSystemStats(int days);
    List<ExternalFoodDiscoveryDTO> getExternalFoodDiscoveries(int limit);
}
