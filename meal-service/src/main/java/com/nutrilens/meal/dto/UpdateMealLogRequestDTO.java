package com.nutrilens.meal.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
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
public class UpdateMealLogRequestDTO {

    @Pattern(regexp = "^(?i)(BREAKFAST|LUNCH|DINNER|SNACK)$", message = "Meal type must be BREAKFAST, LUNCH, DINNER, or SNACK")
    private String mealType;

    @DecimalMin(value = "0.10", message = "Portion scale must be at least 0.10")
    @DecimalMax(value = "5.00", message = "Portion scale must not exceed 5.00")
    private BigDecimal portionScale;

    @Size(max = 2000, message = "Notes must not exceed 2000 characters")
    private String userNotes;
}
