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
public class ClinicalEvaluationDTO {
    private boolean hasCriticalAllergy;
    private boolean requiresSafetyConfirmation;
    /** SAFE | CAUTION | WARNING | CRITICAL */
    private String overallRiskLevel;
    private BigDecimal mealGlycemicLoad;
    private BigDecimal mealSodiumMg;
    private BigDecimal mealPurineMg;
    private BigDecimal mealSaturatedFatG;
    private List<ClinicalAlertDTO> alerts;
}
