package com.nutrilens.meal.controller;

import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.dto.AddWaterIntakeRequestDTO;
import com.nutrilens.meal.dto.WaterIntakeResponseDTO;
import com.nutrilens.meal.service.WaterIntakeService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/water-logs")
@RequiredArgsConstructor
@Slf4j
public class WaterIntakeController {

    private final WaterIntakeService waterIntakeService;

    @Value("${security.internal-token}")
    private String internalServiceToken;

    @GetMapping("/today")
    public ResponseEntity<WaterIntakeResponseDTO> getTodayWaterIntake(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) Integer goalMl,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        String targetUser = SecurityHeaderUtils.resolveTargetUsername(username, gatewayUsername, gatewayRole);
        return ResponseEntity.ok(waterIntakeService.getTodayWaterIntake(targetUser, goalMl));
    }

    @GetMapping("/history")
    public ResponseEntity<List<WaterIntakeResponseDTO>> getWaterIntakeHistory(
            @RequestParam(required = false) String username,
            @RequestParam(required = false, defaultValue = "7") int days,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        String targetUser = SecurityHeaderUtils.resolveTargetUsername(username, gatewayUsername, gatewayRole);
        return ResponseEntity.ok(waterIntakeService.getWaterIntakeHistory(targetUser, days));
    }

    @PostMapping("/add")
    public ResponseEntity<WaterIntakeResponseDTO> addWaterIntake(
            @Valid @RequestBody AddWaterIntakeRequestDTO request,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ID, required = false) String gatewayUserIdHeader) {
        String authenticatedUser = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        Long authenticatedUserId = SecurityHeaderUtils.parseOptionalUserId(gatewayUserIdHeader);
        return ResponseEntity.ok(waterIntakeService.addWaterIntake(authenticatedUserId, authenticatedUser, request));
    }

    @DeleteMapping("/today")
    public ResponseEntity<WaterIntakeResponseDTO> resetTodayWaterIntake(
            @RequestParam(required = false) Integer goalMl,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ID, required = false) String gatewayUserIdHeader) {
        String authenticatedUser = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        Long authenticatedUserId = SecurityHeaderUtils.parseOptionalUserId(gatewayUserIdHeader);
        return ResponseEntity.ok(waterIntakeService.resetTodayWaterIntake(authenticatedUserId, authenticatedUser, goalMl));
    }

    // =========================================================================
    // Internal Microservice Endpoint (Invoked by AI RAG Chatbot)
    // =========================================================================
    @Hidden
    @GetMapping("/internal/today")
    public ResponseEntity<WaterIntakeResponseDTO> getInternalTodayWaterIntake(
            @RequestParam String username,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        return ResponseEntity.ok(waterIntakeService.getTodayWaterIntake(username, null));
    }
}
