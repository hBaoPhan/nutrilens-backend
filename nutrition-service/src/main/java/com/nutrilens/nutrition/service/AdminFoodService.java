package com.nutrilens.nutrition.service;

import com.nutrilens.nutrition.dto.AdminFoodRequestDTO;
import com.nutrilens.nutrition.dto.FoodItemResponseDTO;

public interface AdminFoodService {
    FoodItemResponseDTO createFood(AdminFoodRequestDTO request);
    FoodItemResponseDTO updateFood(Long id, AdminFoodRequestDTO request);
    void softDeleteFood(Long id);
}
