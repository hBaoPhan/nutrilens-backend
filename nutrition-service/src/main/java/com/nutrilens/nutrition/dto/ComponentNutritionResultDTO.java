package com.nutrilens.nutrition.dto;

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
public class ComponentNutritionResultDTO {
    private String foodCode;
    private String displayName;
    private String foodType;
    private String emoji;
    private BigDecimal effectiveVolumeCm3;
    private BigDecimal estimatedWeightGrams;
    private BigDecimal caloriesKcal;
    private BigDecimal proteinGrams;
    private BigDecimal carbGrams;
    private BigDecimal fatGrams;
    private String recognitionSource;
    private Boolean externalDish;
    private List<String> allergenTags;
    private List<String> conditionRisks;
    private List<FoodAllergenDetailDTO> allergenDetails;
    private Integer glycemicIndex;
    private BigDecimal glycemicLoad;
    private BigDecimal estimatedSodiumMg;
    private BigDecimal estimatedPurineMg;
    private BigDecimal estimatedSaturatedFatG;
}
