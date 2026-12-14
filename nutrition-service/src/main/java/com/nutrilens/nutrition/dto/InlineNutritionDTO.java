package com.nutrilens.nutrition.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Validated inline nutrition estimate supplied by Gemini Vision fallback
 * for external dishes (CUSTOM_* / AI_*) that do not yet exist in food_densities.
 * Strictly ignored whenever foodCode matches an active canonical DB entry.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InlineNutritionDTO {

    @Size(max = 150, message = "Display name cannot exceed 150 characters")
    private String displayName;

    @Size(max = 40, message = "Food type cannot exceed 40 characters")
    private String foodType;

    @DecimalMin(value = "0.25", message = "Density must be at least 0.25 g/cm3")
    @DecimalMax(value = "1.50", message = "Density cannot exceed 1.50 g/cm3")
    @Builder.Default
    private BigDecimal densityGramsPerCm3 = BigDecimal.ONE;

    @NotNull(message = "Estimated kcal per 100g is required for external dishes")
    @DecimalMin(value = "0.00", message = "kcal per 100g cannot be negative")
    @DecimalMax(value = "900.00", message = "kcal per 100g exceeds physical food limit (900)")
    private BigDecimal kcalPer100g;

    @DecimalMin(value = "0.00", message = "Protein per 100g cannot be negative")
    @DecimalMax(value = "100.00", message = "Protein per 100g cannot exceed 100g")
    @Builder.Default
    private BigDecimal proteinPer100g = BigDecimal.ZERO;

    @DecimalMin(value = "0.00", message = "Carbs per 100g cannot be negative")
    @DecimalMax(value = "100.00", message = "Carbs per 100g cannot exceed 100g")
    @Builder.Default
    private BigDecimal carbPer100g = BigDecimal.ZERO;

    @DecimalMin(value = "0.00", message = "Fat per 100g cannot be negative")
    @DecimalMax(value = "100.00", message = "Fat per 100g cannot exceed 100g")
    @Builder.Default
    private BigDecimal fatPer100g = BigDecimal.ZERO;

    @Size(max = 32, message = "Recognition source cannot exceed 32 characters")
    private String recognitionSource;
}
