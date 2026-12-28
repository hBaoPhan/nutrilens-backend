package com.nutrilens.nutrition.service.impl;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.exception.EntityNotFoundException;
import com.nutrilens.nutrition.dto.*;
import com.nutrilens.nutrition.entity.FoodAllergenProfile;
import com.nutrilens.nutrition.entity.FoodDensity;
import com.nutrilens.nutrition.repository.FoodAllergenProfileRepository;
import com.nutrilens.nutrition.repository.FoodDensityRepository;
import com.nutrilens.nutrition.repository.NutritionTipRepository;
import com.nutrilens.nutrition.service.ClinicalSafetyEvaluatorService;
import com.nutrilens.nutrition.service.NutritionEngineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class NutritionEngineServiceImpl implements NutritionEngineService {

    private final FoodDensityRepository foodDensityRepository;
    private final NutritionTipRepository nutritionTipRepository;

    @Autowired(required = false)
    private FoodAllergenProfileRepository foodAllergenProfileRepository;

    @Autowired(required = false)
    private ClinicalSafetyEvaluatorService clinicalSafetyEvaluatorService;

    private static final BigDecimal RUNNING_MET = BigDecimal.valueOf(8.3);
    private static final BigDecimal WALKING_MET = BigDecimal.valueOf(3.8);
    private static final BigDecimal CYCLING_MET = BigDecimal.valueOf(6.0);
    private static final BigDecimal OXYGEN_FACTOR = BigDecimal.valueOf(3.5);
    private static final BigDecimal MET_DIVISOR = BigDecimal.valueOf(200);

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "activeFoods", key = "#category == null ? 'ALL' : #category.trim().toUpperCase()")
    public List<FoodItemResponseDTO> getActiveFoods(String category) {
        List<FoodDensity> foods = (category != null && !category.isBlank() && !category.equalsIgnoreCase("ALL"))
                ? foodDensityRepository.findAllByCategoryIgnoreCaseAndIsActiveTrue(category.trim())
                : foodDensityRepository.findAllByIsActiveTrue();

        return foods.stream().map(this::mapToFoodItemResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "activeFoodDTOs", key = "#category == null ? 'ALL' : #category.trim().toUpperCase()")
    public List<FoodItemDTO> getActiveFoodDTOs(String category) {
        List<FoodDensity> foods = (category != null && !category.isBlank() && !category.equalsIgnoreCase("ALL"))
                ? foodDensityRepository.findAllByCategoryIgnoreCaseAndIsActiveTrue(category.trim())
                : foodDensityRepository.findAllByIsActiveTrue();

        return foods.stream().map(this::mapToFoodItemDTO).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public NutritionAnalysisResponseDTO analyzeVolumetricPortion(VolumetricNutritionRequestDTO request) {
        FoodDensity food = foodDensityRepository.findByFoodCodeAndIsActiveTrue(request.getFoodCode())
                .orElseThrow(() -> new EntityNotFoundException("Food density not found: " + request.getFoodCode()));

        BigDecimal effectiveVolume = request.getVolumeCm3()
                .multiply(request.getPortionRatio() != null ? request.getPortionRatio() : BigDecimal.ONE)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal estimatedWeight = effectiveVolume
                .multiply(food.getDensityGramsPerCm3())
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal factor = estimatedWeight.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);

        BigDecimal totalKcal = food.getKcalPer100g().multiply(factor).setScale(1, RoundingMode.HALF_UP);
        BigDecimal protein = food.getProteinPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP);
        BigDecimal carb = food.getCarbPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP);
        BigDecimal fat = food.getFatPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP);

        int runningMins = computeExerciseDuration(totalKcal, RUNNING_MET, request.getUserWeightKg());
        int walkingMins = computeExerciseDuration(totalKcal, WALKING_MET, request.getUserWeightKg());

        return NutritionAnalysisResponseDTO.builder()
                .foodName(food.getDisplayName())
                .effectiveVolumeCm3(effectiveVolume)
                .estimatedWeightGrams(estimatedWeight)
                .totalCaloriesKcal(totalKcal)
                .proteinGrams(protein)
                .carbGrams(carb)
                .fatGrams(fat)
                .runningMinutesNeeded(runningMins)
                .briskWalkingMinutesNeeded(walkingMins)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public MultiNutritionAnalysisResponseDTO analyzeMultiVolumetricPortion(MultiVolumetricNutritionRequestDTO request) {
        BigDecimal totalVolume = BigDecimal.ZERO;
        BigDecimal totalWeight = BigDecimal.ZERO;
        BigDecimal totalKcal = BigDecimal.ZERO;
        BigDecimal totalP = BigDecimal.ZERO;
        BigDecimal totalC = BigDecimal.ZERO;
        BigDecimal totalF = BigDecimal.ZERO;

        List<ComponentNutritionResultDTO> components = new ArrayList<>();
        List<ClinicalSafetyEvaluatorService.EvaluatedComponentInput> clinicalInputs = new ArrayList<>();

        List<String> requestedCodes = request.getComponents().stream()
                .map(VolumetricComponentItemDTO::getFoodCode)
                .filter(Objects::nonNull)
                .map(c -> c.trim().toUpperCase())
                .filter(c -> !c.isEmpty())
                .distinct()
                .collect(Collectors.toList());

        Map<String, List<FoodAllergenProfile>> profilesByCode = Collections.emptyMap();
        if (foodAllergenProfileRepository != null && !requestedCodes.isEmpty()) {
            List<FoodAllergenProfile> fetchedProfiles = foodAllergenProfileRepository.findByFoodCodeIn(requestedCodes);
            if (fetchedProfiles != null && !fetchedProfiles.isEmpty()) {
                profilesByCode = fetchedProfiles.stream()
                        .collect(Collectors.groupingBy(p -> p.getFoodCode().trim().toUpperCase()));
            }
        }

        for (VolumetricComponentItemDTO comp : request.getComponents()) {
            String normalizedCode = comp.getFoodCode() != null ? comp.getFoodCode().trim().toUpperCase() : "";
            FoodDensity food = foodDensityRepository.findByFoodCodeAndIsActiveTrue(normalizedCode).orElse(null);

            BigDecimal effVol = comp.getVolumeCm3()
                    .multiply(comp.getPortionRatio() != null ? comp.getPortionRatio() : BigDecimal.ONE)
                    .setScale(2, RoundingMode.HALF_UP);

            if (food != null) {
                BigDecimal weight = effVol.multiply(food.getDensityGramsPerCm3()).setScale(2, RoundingMode.HALF_UP);
                BigDecimal factor = weight.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);

                BigDecimal kcal = food.getKcalPer100g().multiply(factor).setScale(1, RoundingMode.HALF_UP);
                BigDecimal p = food.getProteinPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP);
                BigDecimal c = food.getCarbPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP);
                BigDecimal f = food.getFatPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP);

                totalVolume = totalVolume.add(effVol);
                totalWeight = totalWeight.add(weight);
                totalKcal = totalKcal.add(kcal);
                totalP = totalP.add(p);
                totalC = totalC.add(c);
                totalF = totalF.add(f);

                String catalogSource = (comp.getInlineNutrition() != null
                        && "GEMINI_CATALOG".equalsIgnoreCase(comp.getInlineNutrition().getRecognitionSource()))
                        ? "GEMINI_CATALOG"
                        : "YOLO_CATALOG";

                ComponentNutritionResultDTO resultDto = ComponentNutritionResultDTO.builder()
                        .foodCode(food.getFoodCode())
                        .displayName(food.getDisplayName())
                        .foodType(food.getFoodType())
                        .emoji(food.getEmoji())
                        .effectiveVolumeCm3(effVol)
                        .estimatedWeightGrams(weight)
                        .caloriesKcal(kcal)
                        .proteinGrams(p)
                        .carbGrams(c)
                        .fatGrams(f)
                        .recognitionSource(catalogSource)
                        .externalDish(Boolean.FALSE)
                        .build();
                components.add(resultDto);
                clinicalInputs.add(new ClinicalSafetyEvaluatorService.EvaluatedComponentInput(
                        resultDto,
                        food,
                        profilesByCode.getOrDefault(food.getFoodCode().trim().toUpperCase(), Collections.emptyList()),
                        comp.getAllergenTags(),
                        comp.getConditionRisks(),
                        comp.getAllergenPresence(),
                        comp.getVisualAllergenNotes()
                ));
            } else if (comp.getInlineNutrition() != null
                    && (normalizedCode.startsWith("CUSTOM_") || normalizedCode.startsWith("AI_"))) {
                InlineNutritionDTO inline = comp.getInlineNutrition();
                BigDecimal density = inline.getDensityGramsPerCm3() != null
                        ? inline.getDensityGramsPerCm3()
                        : BigDecimal.ONE;
                BigDecimal weight = effVol.multiply(density).setScale(2, RoundingMode.HALF_UP);
                BigDecimal factor = weight.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);

                BigDecimal kcal100 = inline.getKcalPer100g() != null ? inline.getKcalPer100g() : BigDecimal.ZERO;
                BigDecimal p100 = inline.getProteinPer100g() != null ? inline.getProteinPer100g() : BigDecimal.ZERO;
                BigDecimal c100 = inline.getCarbPer100g() != null ? inline.getCarbPer100g() : BigDecimal.ZERO;
                BigDecimal f100 = inline.getFatPer100g() != null ? inline.getFatPer100g() : BigDecimal.ZERO;

                BigDecimal kcal = kcal100.multiply(factor).setScale(1, RoundingMode.HALF_UP);
                BigDecimal p = p100.multiply(factor).setScale(2, RoundingMode.HALF_UP);
                BigDecimal c = c100.multiply(factor).setScale(2, RoundingMode.HALF_UP);
                BigDecimal f = f100.multiply(factor).setScale(2, RoundingMode.HALF_UP);

                totalVolume = totalVolume.add(effVol);
                totalWeight = totalWeight.add(weight);
                totalKcal = totalKcal.add(kcal);
                totalP = totalP.add(p);
                totalC = totalC.add(c);
                totalF = totalF.add(f);

                String safeDisplayName = sanitizeInlineDisplayName(inline.getDisplayName(), normalizedCode);
                String safeFoodType = (inline.getFoodType() != null && !inline.getFoodType().isBlank())
                        ? inline.getFoodType().trim().toUpperCase()
                        : "COMPOSITE_DISH";

                ComponentNutritionResultDTO resultDto = ComponentNutritionResultDTO.builder()
                        .foodCode(normalizedCode)
                        .displayName(safeDisplayName)
                        .foodType(safeFoodType)
                        .emoji("✨")
                        .effectiveVolumeCm3(effVol)
                        .estimatedWeightGrams(weight)
                        .caloriesKcal(kcal)
                        .proteinGrams(p)
                        .carbGrams(c)
                        .fatGrams(f)
                        .recognitionSource("GEMINI_EXTERNAL")
                        .externalDish(Boolean.TRUE)
                        .build();
                components.add(resultDto);
                clinicalInputs.add(new ClinicalSafetyEvaluatorService.EvaluatedComponentInput(
                        resultDto,
                        null,
                        Collections.emptyList(),
                        comp.getAllergenTags(),
                        comp.getConditionRisks(),
                        comp.getAllergenPresence(),
                        comp.getVisualAllergenNotes()
                ));
            } else {
                throw new EntityNotFoundException("Food component not found: " + comp.getFoodCode());
            }
        }

        ClinicalSafetyEvaluatorService evaluator = clinicalSafetyEvaluatorService != null
                ? clinicalSafetyEvaluatorService
                : new ClinicalSafetyEvaluatorService();
        ClinicalEvaluationDTO clinicalEvaluation = evaluator.evaluateMeal(clinicalInputs, request);

        int runningMins = computeExerciseDuration(totalKcal, RUNNING_MET, request.getUserWeightKg());
        int walkingMins = computeExerciseDuration(totalKcal, WALKING_MET, request.getUserWeightKg());

        return MultiNutritionAnalysisResponseDTO.builder()
                .summaryTitle("Phân tích tổng hợp khẩu phần AR")
                .totalComponentsCount(components.size())
                .totalEffectiveVolumeCm3(totalVolume)
                .totalEstimatedWeightGrams(totalWeight)
                .totalCaloriesKcal(totalKcal)
                .totalProteinGrams(totalP)
                .totalCarbGrams(totalC)
                .totalFatGrams(totalF)
                .runningMinutesNeeded(runningMins)
                .briskWalkingMinutesNeeded(walkingMins)
                .components(components)
                .clinicalEvaluation(clinicalEvaluation)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<FoodItemDTO> getFoodsByCodes(List<String> foodCodes) {
        if (foodCodes == null || foodCodes.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> cleaned = foodCodes.stream()
                .filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toUpperCase())
                .distinct()
                .collect(Collectors.toList());
        if (cleaned.isEmpty()) {
            return Collections.emptyList();
        }
        return foodDensityRepository.findByFoodCodeInAndIsActiveTrue(cleaned).stream()
                .map(this::mapToFoodItemDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> getActiveCounts() {
        return Map.of(
                "totalFoods", foodDensityRepository.countByIsActiveTrue(),
                "totalTips", nutritionTipRepository.countByIsActiveTrue()
        );
    }

    private static String sanitizeInlineDisplayName(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String cleaned = raw.replaceAll("(?is)<(script|style)\\b[^>]*>.*?</\\1>", " ")
                .replaceAll("<[^>]+>", "")
                .replaceAll("[\\p{Cntrl}]", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (cleaned.isEmpty()) {
            return fallback;
        }
        return cleaned.length() > 120 ? cleaned.substring(0, 120) : cleaned;
    }

    private int computeExerciseDuration(BigDecimal calories, BigDecimal met, BigDecimal userWeightKg) {
        if (calories == null || calories.compareTo(BigDecimal.ZERO) <= 0 || userWeightKg == null || userWeightKg.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        BigDecimal calPerMin = met.multiply(OXYGEN_FACTOR).multiply(userWeightKg).divide(MET_DIVISOR, 4, RoundingMode.HALF_UP);
        if (calPerMin.compareTo(BigDecimal.ZERO) <= 0) return 0;
        return calories.divide(calPerMin, 0, RoundingMode.HALF_UP).intValue();
    }

    private FoodItemResponseDTO mapToFoodItemResponse(FoodDensity food) {
        return AdminFoodServiceImpl.mapToFoodItemResponse(food);
    }

    private FoodItemDTO mapToFoodItemDTO(FoodDensity food) {
        return FoodItemDTO.builder()
                .id(food.getId())
                .foodCode(food.getFoodCode())
                .displayName(food.getDisplayName())
                .category(food.getCategory())
                .foodType(food.getFoodType() != null ? food.getFoodType() : "COMPOSITE_DISH")
                .densityGPerCm3(food.getDensityGramsPerCm3() != null ? food.getDensityGramsPerCm3().doubleValue() : 1.0)
                .kcalPer100g(food.getKcalPer100g() != null ? food.getKcalPer100g().doubleValue() : 100.0)
                .proteinPer100g(food.getProteinPer100g() != null ? food.getProteinPer100g().doubleValue() : 5.0)
                .carbPer100g(food.getCarbPer100g() != null ? food.getCarbPer100g().doubleValue() : 15.0)
                .fatPer100g(food.getFatPer100g() != null ? food.getFatPer100g().doubleValue() : 2.0)
                .servingWeightG(food.getServingWeightG() != null ? food.getServingWeightG().doubleValue() : 100.0)
                .servingVolumeCm3(food.getServingVolumeCm3() != null ? food.getServingVolumeCm3().doubleValue() : 150.0)
                .emoji(food.getEmoji())
                .iconType(food.getIconType())
                .iconBgColor(food.getIconBgColor())
                .iconColor(food.getIconColor())
                .allergenTags(food.getAllergenTags())
                .conditionRisks(food.getConditionRisks())
                .isHighlightedMore(food.getIsHighlightedMore())
                .isActive(food.getIsActive())
                .build();
    }
}
