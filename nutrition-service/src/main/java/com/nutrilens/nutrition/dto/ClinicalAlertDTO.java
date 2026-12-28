package com.nutrilens.nutrition.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClinicalAlertDTO {
    /** Allergen or condition code (e.g. CRUSTACEAN, PEANUT, DIABETES, GOUT) */
    private String code;
    /** ALLERGY | CONDITION */
    private String category;
    /** CRITICAL | HIGH | MODERATE | INFO */
    private String severity;
    /** CONTAINS | HIDDEN_SAUCE | MAY_CONTAIN | DOSE_EXCEEDED | CONDITION_RISK */
    private String presenceType;
    private String triggerFoodCode;
    private String triggerFoodName;
    private String ingredientSource;
    private boolean removable;
    private String title;
    private String message;
    private String metricSummary;
}
