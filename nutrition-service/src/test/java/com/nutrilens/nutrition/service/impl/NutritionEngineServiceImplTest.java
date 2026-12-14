package com.nutrilens.nutrition.service.impl;

import com.nutrilens.common.exception.EntityNotFoundException;
import com.nutrilens.nutrition.dto.InlineNutritionDTO;
import com.nutrilens.nutrition.dto.MultiNutritionAnalysisResponseDTO;
import com.nutrilens.nutrition.dto.MultiVolumetricNutritionRequestDTO;
import com.nutrilens.nutrition.dto.NutritionAnalysisResponseDTO;
import com.nutrilens.nutrition.dto.VolumetricComponentItemDTO;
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
import java.util.List;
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

    @Test
    void analyzeMultiVolumetricPortion_handlesMixedCatalogAndExternalAiDishWithAntiSpoofing() {
        FoodDensity rice = FoodDensity.builder()
                .id(2L)
                .foodCode("COM_TAM")
                .displayName("Cơm Tấm")
                .foodType("COMPOSITE_DISH")
                .emoji("🍚")
                .densityGramsPerCm3(new BigDecimal("1.0000"))
                .kcalPer100g(new BigDecimal("180.00"))
                .proteinPer100g(new BigDecimal("8.00"))
                .carbPer100g(new BigDecimal("25.00"))
                .fatPer100g(new BigDecimal("5.00"))
                .isActive(true)
                .build();
        when(foodDensityRepository.findByFoodCodeAndIsActiveTrue("COM_TAM"))
                .thenReturn(Optional.of(rice));
        when(foodDensityRepository.findByFoodCodeAndIsActiveTrue("CUSTOM_TRA_SUA"))
                .thenReturn(Optional.empty());

        // Spoofed inlineNutrition on catalog food MUST be ignored; external CUSTOM_ dish uses validated inline macros
        VolumetricComponentItemDTO catalogComp = VolumetricComponentItemDTO.builder()
                .foodCode("COM_TAM")
                .volumeCm3(new BigDecimal("200.00"))
                .portionRatio(BigDecimal.ONE)
                .inlineNutrition(InlineNutritionDTO.builder().kcalPer100g(new BigDecimal("1.00")).build())
                .build();

        VolumetricComponentItemDTO externalComp = VolumetricComponentItemDTO.builder()
                .foodCode("CUSTOM_TRA_SUA")
                .volumeCm3(new BigDecimal("300.00"))
                .portionRatio(BigDecimal.ONE)
                .inlineNutrition(InlineNutritionDTO.builder()
                        .displayName("<b>Trà Sữa</b><script>bad()</script> Trân Châu")
                        .densityGramsPerCm3(new BigDecimal("1.00"))
                        .kcalPer100g(new BigDecimal("90.00"))
                        .proteinPer100g(new BigDecimal("1.50"))
                        .carbPer100g(new BigDecimal("16.00"))
                        .fatPer100g(new BigDecimal("2.00"))
                        .build())
                .build();

        MultiVolumetricNutritionRequestDTO req = MultiVolumetricNutritionRequestDTO.builder()
                .userWeightKg(new BigDecimal("65.00"))
                .components(List.of(catalogComp, externalComp))
                .build();

        MultiNutritionAnalysisResponseDTO res = service.analyzeMultiVolumetricPortion(req);

        assertEquals(2, res.getTotalComponentsCount());
        // 200g * 180/100 = 360 kcal (DB authoritative) + 300g * 90/100 = 270 kcal (AI external) = 630 kcal
        assertEquals(0, new BigDecimal("630.0").compareTo(res.getTotalCaloriesKcal()));
        assertEquals(Boolean.FALSE, res.getComponents().get(0).getExternalDish());
        assertEquals(Boolean.TRUE, res.getComponents().get(1).getExternalDish());
        assertEquals("GEMINI_EXTERNAL", res.getComponents().get(1).getRecognitionSource());
        assertEquals("Trà Sữa Trân Châu", res.getComponents().get(1).getDisplayName());
    }
}
