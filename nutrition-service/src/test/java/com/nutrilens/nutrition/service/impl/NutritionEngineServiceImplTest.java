package com.nutrilens.nutrition.service.impl;

import com.nutrilens.common.exception.EntityNotFoundException;
import com.nutrilens.nutrition.dto.NutritionAnalysisResponseDTO;
import com.nutrilens.nutrition.dto.VolumetricNutritionRequestDTO;
import com.nutrilens.nutrition.entity.FoodDensity;
import com.nutrilens.nutrition.repository.FoodDensityRepository;
import com.nutrilens.nutrition.repository.NutritionTipRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NutritionEngineServiceImplTest {

    @Mock
    private FoodDensityRepository foodDensityRepository;
    @Mock
    private NutritionTipRepository nutritionTipRepository;

    @InjectMocks
    private NutritionEngineServiceImpl service;

    @Test
    void analyzeVolumetricPortion_calculatesWeightMacrosAndMetBurnAccurately() {
        FoodDensity chicken = FoodDensity.builder()
                .id(1L)
                .foodCode("CHICKEN_BREAST")
                .displayName("Ức Gà Luộc")
                .densityGramsPerCm3(new BigDecimal("1.0000"))
                .kcalPer100g(new BigDecimal("165.00"))
                .proteinPer100g(new BigDecimal("31.00"))
                .carbPer100g(new BigDecimal("0.00"))
                .fatPer100g(new BigDecimal("3.60"))
                .isActive(true)
                .build();
        when(foodDensityRepository.findByFoodCodeAndIsActiveTrue("CHICKEN_BREAST"))
                .thenReturn(Optional.of(chicken));

        VolumetricNutritionRequestDTO req = VolumetricNutritionRequestDTO.builder()
                .foodCode("CHICKEN_BREAST")
                .volumeCm3(new BigDecimal("200.00"))
                .portionRatio(new BigDecimal("0.50"))
                .userWeightKg(new BigDecimal("65.00"))
                .build();

        NutritionAnalysisResponseDTO res = service.analyzeVolumetricPortion(req);

        assertEquals(0, new BigDecimal("100.00").compareTo(res.getEffectiveVolumeCm3()));
        assertEquals(0, new BigDecimal("100.00").compareTo(res.getEstimatedWeightGrams()));
        assertEquals(0, new BigDecimal("165.0").compareTo(res.getTotalCaloriesKcal()));
        assertEquals(0, new BigDecimal("31.00").compareTo(res.getProteinGrams()));
        assertTrue(res.getRunningMinutesNeeded() > 0);
        assertTrue(res.getBriskWalkingMinutesNeeded() > res.getRunningMinutesNeeded());
    }

    @Test
    void analyzeVolumetricPortion_throwsEntityNotFoundForUnknownCode() {
        when(foodDensityRepository.findByFoodCodeAndIsActiveTrue("UNKNOWN"))
                .thenReturn(Optional.empty());

        VolumetricNutritionRequestDTO req = VolumetricNutritionRequestDTO.builder()
                .foodCode("UNKNOWN")
                .volumeCm3(new BigDecimal("100.00"))
                .userWeightKg(new BigDecimal("65.00"))
                .build();

        assertThrows(EntityNotFoundException.class, () -> service.analyzeVolumetricPortion(req));
    }
}
