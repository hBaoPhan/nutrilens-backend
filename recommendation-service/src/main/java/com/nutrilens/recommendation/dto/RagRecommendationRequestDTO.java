package com.nutrilens.recommendation.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RagRecommendationRequestDTO {

    private UserContextDTO userContext;
    private List<CandidateFoodDTO> candidateFoods;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserContextDTO {
        private Long userId;
        private String username;
        private String fitnessGoal;
        private Double weightKg;
        private Double heightCm;
        private Integer dailyCalorieGoal;
        private Double todayConsumedKcal;
        private Double remainingKcalToday;
        private Double todayConsumedProteinG;
        private Double todayConsumedCarbG;
        private Double todayConsumedFatG;
        private Double dailyProteinTargetG;
        private String targetMealType;
        private Double targetMealKcal;
        private Double targetMealProteinG;
        private List<String> alreadyEatenFoods;
        private List<String> recentMealNames;
        private List<String> healthConditions;
        private List<String> allergies;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CandidateFoodDTO {
        private String foodCode;
        private String displayName;
        private String category;
        private String foodType;
        private Double densityGramsPerCm3;
        private Double servingWeightG;
        private Double kcalPer100g;
        private Double proteinPer100g;
        private Double carbPer100g;
        private Double fatPer100g;
        private List<String> allergenTags;
        private List<String> conditionRisks;
        private String emoji;
        private String iconType;
        private String iconBgColor;
        private String iconColor;
    }
}
