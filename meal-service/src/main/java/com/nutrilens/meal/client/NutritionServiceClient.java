package com.nutrilens.meal.client;

import com.nutrilens.common.dto.response.FoodItemDTO;

import java.util.List;
import java.util.Map;

public interface NutritionServiceClient {

    List<FoodItemDTO> getFoodsByCodes(List<String> foodCodes);

    Map<String, Long> getNutritionCounts();
}
