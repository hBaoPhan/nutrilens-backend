package com.nutrilens.recommendation.client;

import com.nutrilens.common.dto.response.FoodItemDTO;

import java.util.List;

public interface NutritionServiceClient {

    List<FoodItemDTO> getFoods(String category);
}
