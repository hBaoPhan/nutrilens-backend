package com.nutrilens.nutrition.controller;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.NutritionResolutionDTO;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.nutrition.dto.*;
import com.nutrilens.nutrition.service.NutritionEngineService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/nutrition")
@RequiredArgsConstructor
@Slf4j
public class NutritionEngineController {

    private final NutritionEngineService nutritionEngineService;

    @Value("${security.internal-token}")
    private String internalServiceToken;

    @PostMapping("/volumetric-analyze")
    public ResponseEntity<NutritionAnalysisResponseDTO> resolveVolume(
            @Valid @RequestBody VolumetricNutritionRequestDTO request) {
        log.info("[NUTRITION SERVICE] Resolving volume for food code: {}, volume: {} cm3", request.getFoodCode(), request.getVolumeCm3());
        NutritionAnalysisResponseDTO response = nutritionEngineService.analyzeVolumetricPortion(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/multi-volumetric-analyze")
    public ResponseEntity<MultiNutritionAnalysisResponseDTO> resolveVolumeMulti(
            @Valid @RequestBody MultiVolumetricNutritionRequestDTO request) {
        log.info("[NUTRITION SERVICE] Resolving multi-component volume (count: {})", request.getComponents().size());
        MultiNutritionAnalysisResponseDTO response = nutritionEngineService.analyzeMultiVolumetricPortion(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/foods")
    public ResponseEntity<List<FoodItemResponseDTO>> getFoods(
            @RequestParam(required = false, defaultValue = "ALL") String category) {
        List<FoodItemResponseDTO> foods = nutritionEngineService.getActiveFoods(category);
        return ResponseEntity.ok(foods);
    }

    // =========================================================================
    // Internal Microservice Endpoints (Invoked via OpenFeign)
    // =========================================================================
    @Hidden
    @GetMapping("/internal/foods")
    public ResponseEntity<List<FoodItemDTO>> getAllInternalFoods(
            @RequestParam(required = false, defaultValue = "ALL") String category,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        List<FoodItemDTO> dtos = nutritionEngineService.getActiveFoodDTOs(category);
        return ResponseEntity.ok(dtos);
    }

    @Hidden
    @PostMapping("/internal/foods/batch")
    public ResponseEntity<List<FoodItemDTO>> getInternalFoodsBatch(
            @RequestBody List<String> foodCodes,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        return ResponseEntity.ok(nutritionEngineService.getFoodsByCodes(foodCodes));
    }

    @Hidden
    @GetMapping("/internal/stats/counts")
    public ResponseEntity<Map<String, Long>> getInternalStatsCounts(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        return ResponseEntity.ok(nutritionEngineService.getActiveCounts());
    }

    @Hidden
    @GetMapping("/internal/foods/{foodCode}")
    public ResponseEntity<FoodItemDTO> getInternalFoodByCode(
            @PathVariable String foodCode,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        FoodItemDTO dto = nutritionEngineService.getFoodByCode(foodCode);
        return ResponseEntity.ok(dto);
    }

    @Hidden
    @GetMapping("/internal/foods/id/{id}")
    public ResponseEntity<FoodItemDTO> getInternalFoodById(
            @PathVariable Long id,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        FoodItemDTO dto = nutritionEngineService.getFoodById(id);
        return ResponseEntity.ok(dto);
    }

    @Hidden
    @GetMapping("/internal/resolve")
    public ResponseEntity<NutritionResolutionDTO> getInternalResolvedFood(
            @RequestParam String foodCode,
            @RequestParam(required = false, defaultValue = "150.0") Double volumeCm3,
            @RequestParam(required = false, defaultValue = "1.0") Double portionRatio,
            @RequestParam(required = false, defaultValue = "65.0") Double userWeightKg,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        NutritionResolutionDTO dto = nutritionEngineService.resolveSingleFood(foodCode, volumeCm3, portionRatio, userWeightKg);
        return ResponseEntity.ok(dto);
    }
}
