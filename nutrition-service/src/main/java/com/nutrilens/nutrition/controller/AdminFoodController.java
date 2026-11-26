package com.nutrilens.nutrition.controller;

import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.nutrition.dto.AdminFoodRequestDTO;
import com.nutrilens.nutrition.dto.FoodItemResponseDTO;
import com.nutrilens.nutrition.service.AdminFoodService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/admin/foods", "/api/v1/admin/foods"})
@RequiredArgsConstructor
@Slf4j
public class AdminFoodController {

    private final AdminFoodService adminFoodService;

    @PostMapping
    public ResponseEntity<FoodItemResponseDTO> createFood(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            @Valid @RequestBody AdminFoodRequestDTO request) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        FoodItemResponseDTO created = adminFoodService.createFood(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<FoodItemResponseDTO> updateFood(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            @PathVariable Long id,
            @Valid @RequestBody AdminFoodRequestDTO request) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        FoodItemResponseDTO updated = adminFoodService.updateFood(id, request);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteFood(
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole,
            @PathVariable Long id) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        adminFoodService.softDeleteFood(id);
        return ResponseEntity.noContent().build();
    }
}
