package com.nutrilens.meal.client;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.NutritionResolutionDTO;

import java.util.List;
import java.util.Map;

public interface NutritionServiceClient {

    FoodItemDTO getFoodByCode(String foodCode);

    List<FoodItemDTO> getFoodsByCodes(List<String> foodCodes);

    FoodItemDTO getFoodById(Long id);

    Map<String, Long> getNutritionCounts();

    NutritionResolutionDTO resolveFood(
            String foodCode,
            Double volumeCm3,
            Double portionRatio,
            Double userWeightKg);
}
