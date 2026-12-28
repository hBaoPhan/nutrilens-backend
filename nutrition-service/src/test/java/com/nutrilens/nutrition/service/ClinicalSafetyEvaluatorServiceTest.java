package com.nutrilens.nutrition.service;

import com.nutrilens.nutrition.dto.*;
import com.nutrilens.nutrition.entity.FoodAllergenProfile;
import com.nutrilens.nutrition.entity.FoodDensity;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ClinicalSafetyEvaluatorServiceTest {

    private final ClinicalSafetyEvaluatorService evaluator = new ClinicalSafetyEvaluatorService();

    @Test
    void parseUserAllergies_supportsSeverityAndFailSafeDefault() {
        List<ClinicalSafetyEvaluatorService.UserAllergyPreference> parsed =
                evaluator.parseUserAllergies("SEAFOOD, dairy:mild , PEANUT:SEVERE, dairy:severe");

        assertEquals(3, parsed.size());
        assertEquals("SEAFOOD", parsed.get(0).code());
        assertEquals("SEVERE", parsed.get(0).severity());
        // Duplicate DAIRY with both MILD and SEVERE retains stricter SEVERE
        assertEquals("DAIRY", parsed.get(1).code());
        assertEquals("SEVERE", parsed.get(1).severity());
        assertEquals("PEANUT", parsed.get(2).code());
        assertEquals("SEVERE", parsed.get(2).severity());
    }

    @Test
    void evaluateMeal_detectsHiddenCrustaceanAllergenAndRemovablePeanutTopping() {
        FoodDensity bunBoHue = FoodDensity.builder()
                .foodCode("BUN_BO_HUE")
                .displayName("Bún Bò Huế")
                .allergenTags("SEAFOOD")
                .conditionRisks("HYPERTENSION,GASTRITIS")
                .glycemicIndex(56)
                .sodiumMgPer100g(new BigDecimal("480.00"))
                .purineMgPer100g(new BigDecimal("92.00"))
                .saturatedFatGPer100g(new BigDecimal("2.40"))
                .build();

        ComponentNutritionResultDTO bunDto = ComponentNutritionResultDTO.builder()
                .foodCode("BUN_BO_HUE")
                .displayName("Bún Bò Huế")
                .estimatedWeightGrams(new BigDecimal("450.00"))
                .carbGrams(new BigDecimal("60.00"))
                .fatGrams(new BigDecimal("14.00"))
                .build();

        FoodAllergenProfile hiddenSauce = FoodAllergenProfile.builder()
                .foodCode("BUN_BO_HUE")
                .allergenCode("CRUSTACEAN")
                .presenceType("HIDDEN_SAUCE")
                .ingredientSource("Mắm ruốc Huế nêm trong nước dùng")
                .isRemovable(false)
                .build();

        FoodDensity bunThitNuong = FoodDensity.builder()
                .foodCode("BUN_THIT_NUONG")
                .displayName("Bún Thịt Nướng")
                .allergenTags("PEANUT")
                .build();

        ComponentNutritionResultDTO btnDto = ComponentNutritionResultDTO.builder()
                .foodCode("BUN_THIT_NUONG")
                .displayName("Bún Thịt Nướng")
                .estimatedWeightGrams(new BigDecimal("350.00"))
                .carbGrams(new BigDecimal("45.00"))
                .fatGrams(new BigDecimal("10.00"))
                .build();

        FoodAllergenProfile removablePeanut = FoodAllergenProfile.builder()
                .foodCode("BUN_THIT_NUONG")
                .allergenCode("PEANUT")
                .presenceType("MAY_CONTAIN")
                .ingredientSource("Đậu phộng rang rắc mặt tô")
                .isRemovable(true)
                .build();

        MultiVolumetricNutritionRequestDTO req = MultiVolumetricNutritionRequestDTO.builder()
                .userWeightKg(new BigDecimal("65.0"))
                .userAllergies("SEAFOOD:SEVERE,PEANUT:MILD")
                .build();

        ClinicalEvaluationDTO eval = evaluator.evaluateMeal(
                List.of(
                        new ClinicalSafetyEvaluatorService.EvaluatedComponentInput(
                                bunDto, bunBoHue, List.of(hiddenSauce), null, null, null, null),
                        new ClinicalSafetyEvaluatorService.EvaluatedComponentInput(
                                btnDto, bunThitNuong, List.of(removablePeanut), null, null, null, null)
                ),
                req
        );

        assertTrue(eval.isHasCriticalAllergy());
        assertTrue(eval.isRequiresSafetyConfirmation());
        assertEquals("CRITICAL", eval.getOverallRiskLevel());
        assertEquals(2, eval.getAlerts().size());

        ClinicalAlertDTO first = eval.getAlerts().get(0);
        assertEquals("CRUSTACEAN", first.getCode());
        assertEquals("CRITICAL", first.getSeverity());
        assertEquals("HIDDEN_SAUCE", first.getPresenceType());
        assertFalse(first.isRemovable());
        assertTrue(first.getMessage().contains("Mắm ruốc Huế"));

        ClinicalAlertDTO second = eval.getAlerts().get(1);
        assertEquals("PEANUT", second.getCode());
        assertEquals("MODERATE", second.getSeverity());
        assertEquals("MAY_CONTAIN", second.getPresenceType());
        assertTrue(second.isRemovable());
    }

    @Test
    void evaluateMeal_computesDoseAwareDiabetesAndGoutWarnings() {
        FoodDensity rice = FoodDensity.builder()
                .foodCode("RICE_WHITE")
                .displayName("Cơm Trắng")
                .conditionRisks("DIABETES")
                .glycemicIndex(73)
                .sodiumMgPer100g(new BigDecimal("5.00"))
                .purineMgPer100g(new BigDecimal("18.00"))
                .saturatedFatGPer100g(new BigDecimal("0.10"))
                .build();

        FoodDensity chaoLong = FoodDensity.builder()
                .foodCode("CHAO_LONG")
                .displayName("Cháo Lòng")
                .conditionRisks("GOUT")
                .glycemicIndex(68)
                .sodiumMgPer100g(new BigDecimal("390.00"))
                .purineMgPer100g(new BigDecimal("240.00"))
                .saturatedFatGPer100g(new BigDecimal("4.60"))
                .build();

        // Large rice serving (42g carb * 73 GI / 100 = 30.7 GL -> HIGH)
        ComponentNutritionResultDTO riceDto = ComponentNutritionResultDTO.builder()
                .foodCode("RICE_WHITE")
                .displayName("Cơm Trắng")
                .estimatedWeightGrams(new BigDecimal("150.00"))
                .carbGrams(new BigDecimal("42.00"))
                .fatGrams(new BigDecimal("0.50"))
                .build();

        // 100g chao long = 240 mg purine (>= 150mg -> HIGH)
        ComponentNutritionResultDTO chaoDto = ComponentNutritionResultDTO.builder()
                .foodCode("CHAO_LONG")
                .displayName("Cháo Lòng")
                .estimatedWeightGrams(new BigDecimal("100.00"))
                .carbGrams(new BigDecimal("14.00"))
                .fatGrams(new BigDecimal("6.00"))
                .build();

        MultiVolumetricNutritionRequestDTO req = MultiVolumetricNutritionRequestDTO.builder()
                .userWeightKg(new BigDecimal("70.0"))
                .userHealthConditions("DIABETES,GOUT")
                .todayConsumedCarbG(new BigDecimal("120.0"))
                .build();

        ClinicalEvaluationDTO eval = evaluator.evaluateMeal(
                List.of(
                        new ClinicalSafetyEvaluatorService.EvaluatedComponentInput(riceDto, rice, List.of(), null, null, null, null),
                        new ClinicalSafetyEvaluatorService.EvaluatedComponentInput(chaoDto, chaoLong, List.of(), null, null, null, null)
                ),
                req
        );

        assertFalse(eval.isHasCriticalAllergy());
        assertEquals("WARNING", eval.getOverallRiskLevel());
        assertTrue(eval.getMealGlycemicLoad().doubleValue() > 35.0);
        assertTrue(eval.getMealPurineMg().doubleValue() >= 250.0);
        assertTrue(eval.getAlerts().stream().anyMatch(a -> "DIABETES".equals(a.getCode()) && "HIGH".equals(a.getSeverity())));
        assertTrue(eval.getAlerts().stream().anyMatch(a -> "GOUT".equals(a.getCode()) && "HIGH".equals(a.getSeverity())));
    }

    @Test
    void evaluateMeal_usesAiVisionSignalsForExternalCustomDishes() {
        ComponentNutritionResultDTO padThaiDto = ComponentNutritionResultDTO.builder()
                .foodCode("CUSTOM_PAD_THAI")
                .displayName("Pad Thái Tôm Đậu Phộng")
                .estimatedWeightGrams(new BigDecimal("300.00"))
                .carbGrams(new BigDecimal("45.00"))
                .fatGrams(new BigDecimal("12.00"))
                .externalDish(true)
                .build();

        MultiVolumetricNutritionRequestDTO req = MultiVolumetricNutritionRequestDTO.builder()
                .userWeightKg(new BigDecimal("62.0"))
                .userAllergies("PEANUT:SEVERE")
                .build();

        ClinicalEvaluationDTO eval = evaluator.evaluateMeal(
                List.of(new ClinicalSafetyEvaluatorService.EvaluatedComponentInput(
                        padThaiDto,
                        null,
                        List.of(),
                        List.of("PEANUT", "CRUSTACEAN"),
                        List.of(),
                        Map.of("PEANUT", "MAY_CONTAIN", "CRUSTACEAN", "CONTAINS"),
                        "Nhìn thấy đậu phộng giã rắc bên góc đĩa"
                )),
                req
        );

        assertTrue(eval.isHasCriticalAllergy());
        assertTrue(eval.isRequiresSafetyConfirmation());
        assertEquals(1, eval.getAlerts().size());
        assertEquals("PEANUT", eval.getAlerts().get(0).getCode());
        assertTrue(eval.getAlerts().get(0).getMessage().contains("đậu phộng giã"));
    }
}
