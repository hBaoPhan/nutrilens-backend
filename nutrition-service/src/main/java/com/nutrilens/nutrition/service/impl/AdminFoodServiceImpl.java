package com.nutrilens.nutrition.service.impl;

import com.nutrilens.common.event.FoodCatalogChangedEvent;
import com.nutrilens.common.exception.BadRequestException;
import com.nutrilens.common.exception.EntityNotFoundException;
import com.nutrilens.nutrition.dto.AdminFoodRequestDTO;
import com.nutrilens.nutrition.dto.FoodItemResponseDTO;
import com.nutrilens.nutrition.entity.FoodDensity;
import com.nutrilens.nutrition.repository.FoodDensityRepository;
import com.nutrilens.nutrition.service.AdminFoodService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminFoodServiceImpl implements AdminFoodService {

    private final FoodDensityRepository foodDensityRepository;

    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    @CacheEvict(value = {"activeFoods", "activeFoodDTOs"}, allEntries = true)
    public FoodItemResponseDTO createFood(AdminFoodRequestDTO request) {
        String normalizedCode = request.getFoodCode().trim().toUpperCase();
        if (foodDensityRepository.existsByFoodCodeIgnoreCase(normalizedCode)) {
            throw new BadRequestException("Food code already exists: " + normalizedCode);
        }

        FoodDensity food = FoodDensity.builder()
                .foodCode(normalizedCode)
                .displayName(request.getDisplayName().trim())
                .category(request.getCategory() != null ? request.getCategory().trim() : "Lunch")
                .foodType(request.getFoodType() != null ? request.getFoodType().trim() : "COMPOSITE_DISH")
                .densityGramsPerCm3(request.getDensityGramsPerCm3())
                .kcalPer100g(request.getKcalPer100g())
                .proteinPer100g(request.getProteinPer100g() != null ? request.getProteinPer100g() : BigDecimal.ZERO)
                .carbPer100g(request.getCarbPer100g() != null ? request.getCarbPer100g() : BigDecimal.ZERO)
                .fatPer100g(request.getFatPer100g() != null ? request.getFatPer100g() : BigDecimal.ZERO)
                .servingWeightG(request.getServingWeightG() != null ? request.getServingWeightG() : BigDecimal.valueOf(100))
                .servingVolumeCm3(request.getServingVolumeCm3() != null ? request.getServingVolumeCm3() : BigDecimal.valueOf(150))
                .emoji(request.getEmoji() != null ? request.getEmoji() : "🍲")
                .iconType(request.getIconType() != null ? request.getIconType() : "salad")
                .iconBgColor(request.getIconBgColor() != null ? request.getIconBgColor() : "#FFEFE6")
                .iconColor(request.getIconColor() != null ? request.getIconColor() : "#F37340")
                .allergenTags(normalizeCsvTags(request.getAllergenTags()))
                .conditionRisks(normalizeCsvTags(request.getConditionRisks()))
                .isHighlightedMore(Boolean.TRUE.equals(request.getIsHighlightedMore()))
                .isActive(true)
                .build();

        FoodDensity saved = foodDensityRepository.save(food);
        publishFoodCatalogChanged(saved, "CREATED");
        log.info("[ADMIN FOOD SERVICE] Created food code: {} (ID={})", saved.getFoodCode(), saved.getId());
        return mapToFoodItemResponse(saved);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"activeFoods", "activeFoodDTOs"}, allEntries = true)
    public FoodItemResponseDTO updateFood(Long id, AdminFoodRequestDTO request) {
        FoodDensity food = foodDensityRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Food density not found for ID: " + id));

        String normalizedCode = request.getFoodCode().trim().toUpperCase();
        if (!normalizedCode.equalsIgnoreCase(food.getFoodCode())
                && foodDensityRepository.existsByFoodCodeIgnoreCase(normalizedCode)) {
            throw new BadRequestException("Food code already exists: " + normalizedCode);
        }

        food.setFoodCode(normalizedCode);
        food.setDisplayName(request.getDisplayName().trim());
        if (request.getCategory() != null) food.setCategory(request.getCategory().trim());
        if (request.getFoodType() != null) food.setFoodType(request.getFoodType().trim());
        food.setDensityGramsPerCm3(request.getDensityGramsPerCm3());
        food.setKcalPer100g(request.getKcalPer100g());
        if (request.getProteinPer100g() != null) food.setProteinPer100g(request.getProteinPer100g());
        if (request.getCarbPer100g() != null) food.setCarbPer100g(request.getCarbPer100g());
        if (request.getFatPer100g() != null) food.setFatPer100g(request.getFatPer100g());
        if (request.getServingWeightG() != null) food.setServingWeightG(request.getServingWeightG());
        if (request.getServingVolumeCm3() != null) food.setServingVolumeCm3(request.getServingVolumeCm3());
        if (request.getEmoji() != null) food.setEmoji(request.getEmoji());
        if (request.getIconType() != null) food.setIconType(request.getIconType());
        if (request.getIconBgColor() != null) food.setIconBgColor(request.getIconBgColor());
        if (request.getIconColor() != null) food.setIconColor(request.getIconColor());
        if (request.getAllergenTags() != null) food.setAllergenTags(normalizeCsvTags(request.getAllergenTags()));
        if (request.getConditionRisks() != null) food.setConditionRisks(normalizeCsvTags(request.getConditionRisks()));
        if (request.getIsHighlightedMore() != null) food.setIsHighlightedMore(request.getIsHighlightedMore());

        FoodDensity updated = foodDensityRepository.save(food);
        publishFoodCatalogChanged(updated, "UPDATED");
        log.info("[ADMIN FOOD SERVICE] Updated food ID: {}", updated.getId());
        return mapToFoodItemResponse(updated);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"activeFoods", "activeFoodDTOs"}, allEntries = true)
    public void softDeleteFood(Long id) {
        FoodDensity food = foodDensityRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Food density not found for ID: " + id));
        food.setIsActive(false);
        foodDensityRepository.save(food);
        publishFoodCatalogChanged(food, "DELETED");
        log.info("[ADMIN FOOD SERVICE] Soft deleted food ID: {}", id);
    }

    private void publishFoodCatalogChanged(FoodDensity food, String action) {
        if (eventPublisher == null || food == null) {
            return;
        }
        eventPublisher.publishEvent(FoodCatalogChangedEvent.builder()
                .foodId(food.getId())
                .foodCode(food.getFoodCode())
                .displayName(food.getDisplayName())
                .action(action)
                .build());
    }

    static FoodItemResponseDTO mapToFoodItemResponse(FoodDensity food) {
        BigDecimal weight = food.getServingWeightG() != null ? food.getServingWeightG() : BigDecimal.valueOf(100);
        BigDecimal factor = weight.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        BigDecimal kcal100 = food.getKcalPer100g() != null ? food.getKcalPer100g() : BigDecimal.ZERO;
        BigDecimal protein100 = food.getProteinPer100g() != null ? food.getProteinPer100g() : BigDecimal.ZERO;
        BigDecimal carb100 = food.getCarbPer100g() != null ? food.getCarbPer100g() : BigDecimal.ZERO;
        BigDecimal fat100 = food.getFatPer100g() != null ? food.getFatPer100g() : BigDecimal.ZERO;

        return FoodItemResponseDTO.builder()
                .id(food.getId())
                .foodCode(food.getFoodCode())
                .name(food.getDisplayName())
                .displayName(food.getDisplayName())
                .category(food.getCategory())
                .foodType(food.getFoodType())
                .densityGPerCm3(food.getDensityGramsPerCm3())
                .densityGramsPerCm3(food.getDensityGramsPerCm3())
                .kcalPer100g(kcal100)
                .proteinPer100g(protein100)
                .carbPer100g(carb100)
                .fatPer100g(fat100)
                .kcal(kcal100.multiply(factor).setScale(0, RoundingMode.HALF_UP))
                .weightG(weight)
                .volumeCm3(food.getServingVolumeCm3() != null ? food.getServingVolumeCm3() : BigDecimal.valueOf(150))
                .proteinG(protein100.multiply(factor).setScale(0, RoundingMode.HALF_UP))
                .carbsG(carb100.multiply(factor).setScale(0, RoundingMode.HALF_UP))
                .fatG(fat100.multiply(factor).setScale(0, RoundingMode.HALF_UP))
                .emoji(food.getEmoji() != null ? food.getEmoji() : "🥗")
                .iconType(food.getIconType() != null ? food.getIconType() : "salad")
                .iconBgColor(food.getIconBgColor() != null ? food.getIconBgColor() : "#FFEFE6")
                .iconColor(food.getIconColor() != null ? food.getIconColor() : "#F37340")
                .allergenTags(food.getAllergenTags())
                .conditionRisks(food.getConditionRisks())
                .isHighlightedMore(Boolean.TRUE.equals(food.getIsHighlightedMore()))
                .build();
    }

    private static String normalizeCsvTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = java.util.Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(s -> s.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9_]", ""))
                .filter(s -> !s.isBlank())
                .distinct()
                .collect(java.util.stream.Collectors.joining(","));
        return cleaned.isBlank() ? null : cleaned;
    }
}
