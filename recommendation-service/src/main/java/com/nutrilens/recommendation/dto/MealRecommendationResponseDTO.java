package com.nutrilens.recommendation.dto;

import com.nutrilens.common.dto.response.FoodItemDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MealRecommendationResponseDTO {
    private String username;
    private String currentMealType;
    private String recommendedDish;
    private String foodCode;
    private BigDecimal targetDailyKcal;
    private BigDecimal consumedTodayKcal;
    private BigDecimal remainingTodayKcal;
    private String status; // "ON_TRACK", "DEFICIT", "SURPLUS"
    private String healthGoal;
    private String aiAdvice;
    private String modelSource;
    private String recommendationType; // SINGLE_DISH, EAT_CLEAN_COMBO, NO_SAFE_MATCH
    private List<FoodItemDTO> candidateDishes;
    private List<RecommendedDishItemDTO> recommendedDishes;
    private List<RecommendedDishItemDTO> comboItems;
    private List<String> clinicalWarnings;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecommendedDishItemDTO {
        private String foodCode;
        private String displayName;
        private String category;
        private Double suggestedWeightG;
        private Double suggestedVolumeCm3;
        private Double estimatedKcal;
        private Double proteinG;
        private Double carbG;
        private Double fatG;
        private Double matchScore;
        private String suitabilityNote;
        private String emoji;
        private String iconType;
        private String iconBgColor;
        private String iconColor;
    }
}
