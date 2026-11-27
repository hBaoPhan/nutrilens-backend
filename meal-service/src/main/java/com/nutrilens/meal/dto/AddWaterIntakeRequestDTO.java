package com.nutrilens.meal.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AddWaterIntakeRequestDTO {

    @NotNull(message = "deltaMl is required")
    @Min(value = -10000, message = "deltaMl cannot be less than -10000 ml")
    @Max(value = 10000, message = "deltaMl cannot exceed 10000 ml")
    private Integer deltaMl;

    @Min(value = 500, message = "goalMl must be at least 500 ml")
    @Max(value = 10000, message = "goalMl cannot exceed 10000 ml")
    private Integer goalMl;

    /**
     * Optional target date in YYYY-MM-DD format; defaults to today (Asia/Ho_Chi_Minh).
     */
    private String logDate;
}
