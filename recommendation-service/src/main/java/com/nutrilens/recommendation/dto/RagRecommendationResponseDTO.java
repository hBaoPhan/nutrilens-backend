package com.nutrilens.recommendation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class RagRecommendationResponseDTO {
    private String status;
    private String mealType;
    private Double targetMealKcal;
    private Double remainingKcalToday;
    private String aiReasoningSummary;
    private String modelSource;
    private String recommendationType; // SINGLE_DISH, EAT_CLEAN_COMBO, NO_SAFE_MATCH
    private List<RecommendedDishDTO> recommendedDishes;
    private List<RecommendedDishDTO> comboItems;
    private List<String> clinicalWarnings;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RecommendedDishDTO {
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
    }
}
