package com.nutrilens.nutrition.controller;

import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.nutrition.dto.CreateNutritionTipRequestDTO;
import com.nutrilens.nutrition.dto.NutritionTipResponseDTO;
import com.nutrilens.nutrition.service.NutritionTipService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping({"/api/nutrition/tips", "/api/v1/nutrition/tips", "/api/v1/tips", "/api/tips"})
@RequiredArgsConstructor
@Slf4j
public class NutritionTipController {

    private final NutritionTipService nutritionTipService;

    @GetMapping
    public ResponseEntity<List<NutritionTipResponseDTO>> getTips(
            @RequestParam(required = false, defaultValue = "ALL") String targetGoal) {
        List<NutritionTipResponseDTO> tips = nutritionTipService.getAllActiveTips(targetGoal);
        return ResponseEntity.ok(tips);
    }

    @GetMapping("/random")
    public ResponseEntity<NutritionTipResponseDTO> getRandomTip() {
        NutritionTipResponseDTO tip = nutritionTipService.getRandomTip();
        return ResponseEntity.ok(tip);
    }

    @PostMapping
    public ResponseEntity<NutritionTipResponseDTO> createTip(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            @Valid @RequestBody CreateNutritionTipRequestDTO request) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN, SecurityHeaderUtils.ROLE_NUTRITIONIST);
        NutritionTipResponseDTO tip = nutritionTipService.createTip(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(tip);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTip(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            @PathVariable Long id) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN, SecurityHeaderUtils.ROLE_NUTRITIONIST);
        nutritionTipService.deleteTip(id);
        return ResponseEntity.noContent().build();
    }
}
