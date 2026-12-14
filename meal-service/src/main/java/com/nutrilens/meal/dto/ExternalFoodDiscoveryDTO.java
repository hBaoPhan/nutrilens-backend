package com.nutrilens.meal.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Aggregated discovery candidate for external dishes recognized by Gemini Vision fallback.
 * Surfaced to Admin in Web Portal for 1-click promotion into the canonical food_densities catalog.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExternalFoodDiscoveryDTO {
    private String foodCode;
    private String suggestedDisplayName;
    private long scanCount;
    private long uniqueUsersCount;
    private BigDecimal avgKcal;
    private BigDecimal avgWeightG;
    private BigDecimal avgVolumeCm3;
    private BigDecimal avgDensityGramsPerCm3;
    private BigDecimal avgKcalPer100g;
    private BigDecimal avgProteinPer100g;
    private BigDecimal avgCarbPer100g;
    private BigDecimal avgFatPer100g;
    private LocalDateTime lastScannedAt;
    private boolean alreadyInCatalog;
}
