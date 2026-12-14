package com.nutrilens.meal.dto;

import jakarta.validation.constraints.DecimalMax;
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
public class CreateMealItemRequestDTO {

    @NotBlank(message = "Food code is required")
    @Size(max = 50, message = "Food code cannot exceed 50 characters")
    private String foodCode;

    @Size(max = 150, message = "Food name cannot exceed 150 characters")
    private String foodName;

    @Builder.Default
    private BigDecimal portionRatio = BigDecimal.ONE;

    private BigDecimal rawVolumeCm3;

    private BigDecimal effectiveVolumeCm3;

    private BigDecimal estimatedWeightG;

    @NotNull(message = "Calculated kcal is required")
    @DecimalMin(value = "0.00", message = "Calculated kcal cannot be negative")
    @DecimalMax(value = "5000.00", message = "Calculated kcal exceeds realistic single-item limit")
    private BigDecimal calculatedKcal;

    @DecimalMin(value = "0.00", message = "Protein cannot be negative")
    private BigDecimal proteinG;

    @DecimalMin(value = "0.00", message = "Carbs cannot be negative")
    private BigDecimal carbG;

    @DecimalMin(value = "0.00", message = "Fat cannot be negative")
    private BigDecimal fatG;

    @Builder.Default
    private BigDecimal confidenceScore = new BigDecimal("0.950");

    @Size(max = 32, message = "Recognition source cannot exceed 32 characters")
    private String recognitionSource;

    private Boolean aiEstimated;
}
