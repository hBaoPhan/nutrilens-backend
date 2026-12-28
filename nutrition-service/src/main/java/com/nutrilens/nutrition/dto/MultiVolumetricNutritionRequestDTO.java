package com.nutrilens.nutrition.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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
public class MultiVolumetricNutritionRequestDTO {

    @NotEmpty(message = "Scanned components list cannot be empty")
    @Valid
    private List<VolumetricComponentItemDTO> components;

    @NotNull(message = "User body weight is required for MET burn estimation")
    @DecimalMin(value = "30.0", message = "User weight must be at least 30.0 kg")
    @DecimalMax(value = "250.0", message = "User weight exceeds maximum allowable limit")
    private BigDecimal userWeightKg;

    /** Optional user allergies CSV (supports severity suffix, e.g. SEAFOOD:SEVERE,DAIRY:MILD) */
    @Size(max = 255)
    @Pattern(regexp = "^[A-Za-z0-9_,:\\s]*$", message = "Invalid allergies format")
    private String userAllergies;

    /** Optional user chronic health conditions CSV (e.g. DIABETES,GOUT,HYPERTENSION) */
    @Size(max = 255)
    @Pattern(regexp = "^[A-Za-z0-9_,\\s]*$", message = "Invalid health conditions format")
    private String userHealthConditions;

    @DecimalMin(value = "0.0")
    private BigDecimal todayConsumedCarbG;

    @DecimalMin(value = "0.0")
    private BigDecimal todayConsumedFatG;

    @DecimalMin(value = "0.0")
    private BigDecimal todayConsumedSodiumMg;

    @DecimalMin(value = "0.0")
    private BigDecimal todayConsumedKcal;

    private Integer dailyCalorieGoal;
}
