package com.nutrilens.nutrition.dto;

import jakarta.validation.Valid;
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
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VolumetricComponentItemDTO {

    @NotBlank(message = "Component food identifier code is required")
    private String foodCode;

    @NotNull(message = "Component volume in cm3 is required")
    @DecimalMin(value = "0.50", message = "Component volume must be at least 0.50 cm3")
    @DecimalMax(value = "4000.00", message = "Component volume exceeds allowable physical limit")
    private BigDecimal volumeCm3;

    @NotNull(message = "Component portion ratio is required")
    @DecimalMin(value = "0.05", message = "Portion ratio cannot be under 5%")
    @DecimalMax(value = "2.50", message = "Portion ratio cannot exceed 250%")
    @Builder.Default
    private BigDecimal portionRatio = BigDecimal.ONE;

    @Valid
    private InlineNutritionDTO inlineNutrition;

    @Size(max = 15, message = "At most 15 allergen tags per component")
    private List<String> allergenTags;

    @Size(max = 10, message = "At most 10 condition risks per component")
    private List<String> conditionRisks;

    private Map<String, String> allergenPresence;

    @Size(max = 300, message = "Visual allergen notes cannot exceed 300 characters")
    private String visualAllergenNotes;
}
