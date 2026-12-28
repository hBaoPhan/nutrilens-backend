package com.nutrilens.nutrition.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FoodAllergenDetailDTO {
    private String allergenCode;
    /** CONTAINS | HIDDEN_SAUCE | MAY_CONTAIN */
    private String presenceType;
    private String ingredientSource;
    private boolean removable;
}
