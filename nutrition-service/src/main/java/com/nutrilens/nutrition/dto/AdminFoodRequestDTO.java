package com.nutrilens.nutrition.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminFoodRequestDTO {

    @NotBlank(message = "Food code is required")
    @Size(max = 64, message = "Food code must not exceed 64 characters")
    private String foodCode;

    @NotBlank(message = "Display name is required")
    @Size(max = 120, message = "Display name must not exceed 120 characters")
    private String displayName;

    @Size(max = 50)
    private String category;

    @Size(max = 50)
    private String foodType;

    @NotNull(message = "Density is required")
    @DecimalMin(value = "0.01", message = "Density must be greater than 0")
    private BigDecimal densityGramsPerCm3;

    @NotNull(message = "Kcal per 100g is required")
    @DecimalMin(value = "0.0", message = "Kcal per 100g cannot be negative")
    private BigDecimal kcalPer100g;

    @DecimalMin(value = "0.0", message = "Protein per 100g cannot be negative")
    private BigDecimal proteinPer100g;

    @DecimalMin(value = "0.0", message = "Carbs per 100g cannot be negative")
    private BigDecimal carbPer100g;

    @DecimalMin(value = "0.0", message = "Fat per 100g cannot be negative")
    private BigDecimal fatPer100g;

    @DecimalMin(value = "1.0", message = "Serving weight must be at least 1g")
    private BigDecimal servingWeightG;

    @DecimalMin(value = "1.0", message = "Serving volume must be at least 1cm3")
    private BigDecimal servingVolumeCm3;

    @Size(max = 16)
    private String emoji;

    @Size(max = 50)
    private String iconType;

    @Size(max = 32)
    private String iconBgColor;

    @Size(max = 32)
    private String iconColor;

    @Size(max = 150, message = "Allergen tags must not exceed 150 characters")
    private String allergenTags;

    @Size(max = 150, message = "Condition risks must not exceed 150 characters")
    private String conditionRisks;

    private Boolean isHighlightedMore;
}
