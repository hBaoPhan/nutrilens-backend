package com.nutrilens.recommendation.client;

import java.math.BigDecimal;

public interface MealServiceClient {

    BigDecimal getTodayCalories(String username);
}
