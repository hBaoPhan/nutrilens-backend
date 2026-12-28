package com.nutrilens.meal.controller;

import com.nutrilens.common.exception.ForbiddenException;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.dto.AdminSystemStatsResponseDTO;
import com.nutrilens.meal.dto.CreateMealLogRequestDTO;
import com.nutrilens.meal.dto.ExternalFoodDiscoveryDTO;
import com.nutrilens.meal.dto.MealLogResponseDTO;
import com.nutrilens.meal.dto.UpdateMealLogRequestDTO;
import com.nutrilens.meal.job.WeeklyDigestSchedulerJob;
import com.nutrilens.meal.service.DailyAnalyticsProjectionService;
import com.nutrilens.meal.service.MealLogService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@Slf4j
public class MealLogController {

    private final MealLogService mealLogService;

    @Autowired(required = false)
    private DailyAnalyticsProjectionService dailyAnalyticsProjectionService;

    @Autowired(required = false)
    private WeeklyDigestSchedulerJob weeklyDigestSchedulerJob;

    @Value("${security.internal-token}")
    private String internalServiceToken;

    @GetMapping("/api/v1/nutrition/meal-logs")
    public ResponseEntity<List<MealLogResponseDTO>> getMealLogs(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String mealType,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ID, required = false) String gatewayUserIdHeader,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {

        String authenticatedUser = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        Long authenticatedUserId = SecurityHeaderUtils.parseOptionalUserId(gatewayUserIdHeader);
        boolean isAdmin = SecurityHeaderUtils.isAdmin(gatewayRole);

        String effectiveUsername = username;
        Long effectiveUserId = userId;

        if (!isAdmin) {
            if (username != null && !username.isBlank() && !username.trim().equalsIgnoreCase(authenticatedUser)) {
                throw new ForbiddenException("Forbidden: Cannot view another user's meal logs");
            }
            if (userId != null && authenticatedUserId != null && !userId.equals(authenticatedUserId)) {
                throw new ForbiddenException("Forbidden: Cannot view another user's meal logs");
            }
            effectiveUsername = authenticatedUser;
            effectiveUserId = null;
        }

        boolean hasFilter = (date != null && !date.trim().isEmpty())
                || (mealType != null && !mealType.trim().isEmpty())
                || (effectiveUsername != null && !effectiveUsername.trim().isEmpty());

        if (page != null || size != null) {
            int safePage = Math.max(0, page != null ? page : 0);
            int safeSize = Math.min(100, Math.max(1, size != null ? size : 20));
            Pageable pageable = PageRequest.of(safePage, safeSize);
            Page<MealLogResponseDTO> resultPage = hasFilter
                    ? mealLogService.getFilteredMealLogs(effectiveUsername, date, mealType, pageable)
                    : mealLogService.getRecentMealLogs(effectiveUserId, effectiveUsername, pageable);
            return ResponseEntity.ok()
                    .header("X-Total-Count", String.valueOf(resultPage.getTotalElements()))
                    .body(resultPage.getContent());
        }

        List<MealLogResponseDTO> logs = hasFilter
                ? mealLogService.getFilteredMealLogs(effectiveUsername, date, mealType)
                : mealLogService.getRecentMealLogs(effectiveUserId, effectiveUsername);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(logs.size()))
                .body(logs);
    }

    @GetMapping("/api/v1/nutrition/meal-logs/{id}")
    public ResponseEntity<MealLogResponseDTO> getMealLogById(
            @PathVariable Long id,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        MealLogResponseDTO mealLog = mealLogService.getMealLogById(id);
        SecurityHeaderUtils.assertOwnerOrAdmin(mealLog.getUsername(), gatewayUsername, gatewayRole);
        return ResponseEntity.ok(mealLog);
    }

    @PostMapping("/api/v1/nutrition/meal-logs")
    public ResponseEntity<MealLogResponseDTO> createMealLog(
            @Valid @RequestBody CreateMealLogRequestDTO request,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ID, required = false) String gatewayUserIdHeader,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {

        String targetUsername = SecurityHeaderUtils.resolveTargetUsername(
                request.getUsername(), gatewayUsername, gatewayRole);
        Long authenticatedUserId = SecurityHeaderUtils.parseOptionalUserId(gatewayUserIdHeader);

        if (!SecurityHeaderUtils.isAdmin(gatewayRole)) {
            if (request.getUserId() != null && authenticatedUserId != null && !request.getUserId().equals(authenticatedUserId)) {
                throw new ForbiddenException("Forbidden: Cannot create meal logs for another user");
            }
            request.setUserId(authenticatedUserId);
        }
        request.setUsername(targetUsername);

        MealLogResponseDTO created = mealLogService.createMealLog(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/api/v1/nutrition/meal-logs/{id}")
    public ResponseEntity<MealLogResponseDTO> updateMealLog(
            @PathVariable Long id,
            @Valid @RequestBody UpdateMealLogRequestDTO request,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        String authenticatedUser = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        MealLogResponseDTO updated = mealLogService.updateMealLog(id, request, authenticatedUser, gatewayRole);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/api/v1/nutrition/meal-logs/{id}")
    public ResponseEntity<Void> deleteMealLog(
            @PathVariable Long id,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_USERNAME, required = false) String gatewayUsername,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        String authenticatedUser = SecurityHeaderUtils.requireAuthenticatedUsername(gatewayUsername);
        mealLogService.deleteMealLog(id, authenticatedUser, gatewayRole);
        return ResponseEntity.noContent().build();
    }

    @Hidden
    @GetMapping("/api/v1/meal-logs/internal/today-calories")
    public ResponseEntity<BigDecimal> getTodayCalories(
            @RequestParam String username,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        BigDecimal totalToday = mealLogService.getTodayCalories(username);
        return ResponseEntity.ok(totalToday);
    }

    @GetMapping("/api/v1/admin/stats")
    public ResponseEntity<AdminSystemStatsResponseDTO> getAdminStats(
            @RequestParam(required = false) Integer days,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        AdminSystemStatsResponseDTO stats = (days != null)
                ? mealLogService.getAdminSystemStats(days)
                : mealLogService.getAdminSystemStats();
        return ResponseEntity.ok(stats);
    }

    @GetMapping("/api/v1/admin/stats/external-foods")
    public ResponseEntity<List<ExternalFoodDiscoveryDTO>> getExternalFoodDiscoveries(
            @RequestParam(defaultValue = "20") int limit,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        return ResponseEntity.ok(mealLogService.getExternalFoodDiscoveries(limit));
    }

    @PostMapping("/api/v1/admin/stats/rebuild-projections")
    public ResponseEntity<Map<String, Object>> rebuildAnalyticsProjections(
            @RequestParam(defaultValue = "90") int days,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        int rebuilt = dailyAnalyticsProjectionService != null
                ? dailyAnalyticsProjectionService.rebuildProjections(days)
                : 0;
        return ResponseEntity.ok(Map.of(
                "success", true,
                "rebuiltDays", rebuilt
        ));
    }

    @PostMapping("/api/v1/admin/stats/trigger-weekly-digest")
    public ResponseEntity<Map<String, Object>> triggerWeeklyDigest(
            @RequestParam(required = false) String username,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_USER_ROLE, required = false) String gatewayRole) {
        SecurityHeaderUtils.requireRole(gatewayRole, SecurityHeaderUtils.ROLE_ADMIN);
        int queued = weeklyDigestSchedulerJob != null
                ? weeklyDigestSchedulerJob.dispatchWeeklyDigest(username)
                : 0;
        return ResponseEntity.ok(Map.of(
                "success", true,
                "queuedEmails", queued
        ));
    }
}
