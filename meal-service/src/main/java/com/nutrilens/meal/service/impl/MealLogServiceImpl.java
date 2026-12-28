package com.nutrilens.meal.service.impl;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.LabelCountDTO;
import com.nutrilens.common.dto.response.UserAnalyticsSummaryDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.event.MealLoggedEvent;
import com.nutrilens.common.exception.EntityNotFoundException;
import com.nutrilens.common.exception.UnauthorizedException;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.client.AuthServiceClient;
import com.nutrilens.meal.client.NutritionServiceClient;
import com.nutrilens.meal.dto.AdminSystemStatsResponseDTO;
import com.nutrilens.meal.dto.CreateMealItemRequestDTO;
import com.nutrilens.meal.dto.CreateMealLogRequestDTO;
import com.nutrilens.meal.dto.ExternalFoodDiscoveryDTO;
import com.nutrilens.meal.dto.MealItemResponseDTO;
import com.nutrilens.meal.dto.MealLogResponseDTO;
import com.nutrilens.meal.dto.UpdateMealLogRequestDTO;
import com.nutrilens.meal.entity.DailyMealAnalyticsProjection;
import com.nutrilens.meal.entity.DailyWaterIntake;
import com.nutrilens.meal.entity.MealItem;
import com.nutrilens.meal.entity.MealLog;
import com.nutrilens.meal.repository.ChatConversationRepository;
import com.nutrilens.meal.repository.ChatMessageRepository;
import com.nutrilens.meal.repository.DailyWaterIntakeRepository;
import com.nutrilens.meal.repository.MealItemRepository;
import com.nutrilens.meal.repository.MealLogRepository;
import com.nutrilens.meal.service.DailyAnalyticsProjectionService;
import com.nutrilens.meal.service.MealLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class MealLogServiceImpl implements MealLogService {

    private final MealLogRepository mealLogRepository;
    private final MealItemRepository mealItemRepository;
    private final AuthServiceClient authServiceClient;
    private final NutritionServiceClient nutritionServiceClient;

    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    @Autowired(required = false)
    private DailyWaterIntakeRepository dailyWaterIntakeRepository;

    @Autowired(required = false)
    private ChatConversationRepository chatConversationRepository;

    @Autowired(required = false)
    private ChatMessageRepository chatMessageRepository;

    @Autowired(required = false)
    private DailyAnalyticsProjectionService dailyAnalyticsProjectionService;

    private static final BigDecimal RUNNING_MET = BigDecimal.valueOf(8.3);
    private static final BigDecimal WALKING_MET = BigDecimal.valueOf(3.8);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm");

    @Override
    @Transactional(readOnly = true)
    public List<MealLogResponseDTO> getRecentMealLogs(Long userId, String username) {
        List<MealLog> logs;
        if (userId != null && userId > 0) {
            logs = mealLogRepository.findByUserIdOrderByLoggedAtDesc(userId);
        } else if (username != null && !username.trim().isEmpty()) {
            logs = mealLogRepository.findByUsernameOrderByLoggedAtDesc(username.trim());
        } else {
            logs = mealLogRepository.findAllByOrderByLoggedAtDesc();
        }
        Map<String, FoodItemDTO> foodMetadata = fetchFoodCatalogForLogs(logs);
        Map<String, String> userFullNames = resolveUserFullNames(logs);
        return logs.stream().map(l -> mapToDTO(l, foodMetadata, userFullNames)).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<MealLogResponseDTO> getRecentMealLogs(Long userId, String username, Pageable pageable) {
        Page<MealLog> logs;
        if (userId != null && userId > 0) {
            logs = mealLogRepository.findByUserIdOrderByLoggedAtDesc(userId, pageable);
        } else if (username != null && !username.trim().isEmpty()) {
            logs = mealLogRepository.findByUsernameOrderByLoggedAtDesc(username.trim(), pageable);
        } else {
            logs = mealLogRepository.findAllByOrderByLoggedAtDesc(pageable);
        }
        Map<String, FoodItemDTO> foodMetadata = fetchFoodCatalogForLogs(logs.getContent());
        Map<String, String> userFullNames = resolveUserFullNames(logs.getContent());
        return logs.map(l -> mapToDTO(l, foodMetadata, userFullNames));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MealLogResponseDTO> getFilteredMealLogs(String username, String date, String mealType) {
        DateRange range = parseDateRange(date);
        String cleanUsername = (username != null && !username.trim().isEmpty()) ? username.trim() : null;
        String cleanMealType = (mealType != null && !mealType.trim().isEmpty() && !mealType.equalsIgnoreCase("ALL")) ? mealType.trim() : null;

        List<MealLog> logs = mealLogRepository.findFiltered(cleanUsername, range.start, range.end, cleanMealType);
        Map<String, FoodItemDTO> foodMetadata = fetchFoodCatalogForLogs(logs);
        Map<String, String> userFullNames = resolveUserFullNames(logs);
        return logs.stream().map(l -> mapToDTO(l, foodMetadata, userFullNames)).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<MealLogResponseDTO> getFilteredMealLogs(String username, String date, String mealType, Pageable pageable) {
        DateRange range = parseDateRange(date);
        String cleanUsername = (username != null && !username.trim().isEmpty()) ? username.trim() : null;
        String cleanMealType = (mealType != null && !mealType.trim().isEmpty() && !mealType.equalsIgnoreCase("ALL")) ? mealType.trim() : null;

        Page<MealLog> logs = mealLogRepository.findFiltered(cleanUsername, range.start, range.end, cleanMealType, pageable);
        Map<String, FoodItemDTO> foodMetadata = fetchFoodCatalogForLogs(logs.getContent());
        Map<String, String> userFullNames = resolveUserFullNames(logs.getContent());
        return logs.map(l -> mapToDTO(l, foodMetadata, userFullNames));
    }

    @Override
    @Transactional(readOnly = true)
    public MealLogResponseDTO getMealLogById(Long id) {
        MealLog mealLog = mealLogRepository.findWithItemsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Meal log not found with ID: " + id));
        Map<String, FoodItemDTO> foodMetadata = fetchFoodCatalogForLogs(List.of(mealLog));
        Map<String, String> userFullNames = resolveUserFullNames(List.of(mealLog));
        return mapToDTO(mealLog, foodMetadata, userFullNames);
    }

    @Override
    @Transactional
    public MealLogResponseDTO updateMealLog(Long id, UpdateMealLogRequestDTO request, String authenticatedUsername, String authenticatedRole) {
        MealLog mealLog = mealLogRepository.findWithItemsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Meal log not found with ID: " + id));

        SecurityHeaderUtils.assertOwnerOrAdmin(mealLog.getUsername(), authenticatedUsername, authenticatedRole);

        if (request.getMealType() != null && !request.getMealType().isBlank()) {
            mealLog.setMealType(request.getMealType().trim().toUpperCase());
        }
        if (request.getUserNotes() != null) {
            mealLog.setUserNotes(request.getUserNotes().trim());
        }
        if (request.getPortionScale() != null && request.getPortionScale().compareTo(BigDecimal.ONE) != 0) {
            BigDecimal scale = request.getPortionScale();
            if (mealLog.getItems() != null && !mealLog.getItems().isEmpty()) {
                BigDecimal sumVol = BigDecimal.ZERO;
                BigDecimal sumWeight = BigDecimal.ZERO;
                BigDecimal sumKcal = BigDecimal.ZERO;
                BigDecimal sumP = BigDecimal.ZERO;
                BigDecimal sumC = BigDecimal.ZERO;
                BigDecimal sumF = BigDecimal.ZERO;

                for (MealItem item : mealLog.getItems()) {
                    BigDecimal newRatio = item.getPortionRatio().multiply(scale).setScale(3, RoundingMode.HALF_UP);
                    if (newRatio.compareTo(new BigDecimal("9.999")) > 0) {
                        newRatio = new BigDecimal("9.999");
                    }
                    item.setPortionRatio(newRatio);
                    item.setEffectiveVolumeCm3(item.getEffectiveVolumeCm3().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                    item.setEstimatedWeightG(item.getEstimatedWeightG().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                    item.setCalculatedKcal(item.getCalculatedKcal().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                    item.setProteinG(item.getProteinG().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                    item.setCarbG(item.getCarbG().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                    item.setFatG(item.getFatG().multiply(scale).setScale(2, RoundingMode.HALF_UP));

                    sumVol = sumVol.add(item.getEffectiveVolumeCm3());
                    sumWeight = sumWeight.add(item.getEstimatedWeightG());
                    sumKcal = sumKcal.add(item.getCalculatedKcal());
                    sumP = sumP.add(item.getProteinG());
                    sumC = sumC.add(item.getCarbG());
                    sumF = sumF.add(item.getFatG());
                }

                mealLog.setTotalVolumeCm3(sumVol.setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalWeightG(sumWeight.setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalKcal(sumKcal.setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalProteinG(sumP.setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalCarbG(sumC.setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalFatG(sumF.setScale(2, RoundingMode.HALF_UP));
            } else {
                mealLog.setTotalVolumeCm3(mealLog.getTotalVolumeCm3().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalWeightG(mealLog.getTotalWeightG().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalKcal(mealLog.getTotalKcal().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalProteinG(mealLog.getTotalProteinG().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalCarbG(mealLog.getTotalCarbG().multiply(scale).setScale(2, RoundingMode.HALF_UP));
                mealLog.setTotalFatG(mealLog.getTotalFatG().multiply(scale).setScale(2, RoundingMode.HALF_UP));
            }
        }

        MealLog updated = mealLogRepository.save(mealLog);
        publishMealLoggedEvent(updated, "UPDATED");
        log.info("[MEAL SERVICE] Updated meal log ID={} by user={}", id, authenticatedUsername);
        return mapToDTO(updated, fetchFoodCatalogForLogs(List.of(updated)), resolveUserFullNames(List.of(updated)));
    }

    @Override
    @Transactional
    public void deleteMealLog(Long id, String authenticatedUsername, String authenticatedRole) {
        MealLog mealLog = mealLogRepository.findWithItemsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Meal log not found with ID: " + id));

        SecurityHeaderUtils.assertOwnerOrAdmin(mealLog.getUsername(), authenticatedUsername, authenticatedRole);
        mealLogRepository.delete(mealLog);
        publishMealLoggedEvent(mealLog, "DELETED");
        log.info("[MEAL SERVICE] Deleted meal log ID={} (owner={}) by user={}", id, mealLog.getUsername(), authenticatedUsername);
    }

    @Override
    @Transactional
    public MealLogResponseDTO createMealLog(CreateMealLogRequestDTO request) {
        log.info("[MEAL SERVICE] Creating new meal log for user: {}, mealType: {}", request.getUsername(), request.getMealType());

        // 1. Resolve user profile via AuthServiceClient
        String targetUsername = request.getUsername();
        Long targetUserId = request.getUserId();
        String targetFullName = null;

        try {
            if (targetUsername != null && !targetUsername.isBlank()) {
                UserSummaryDTO userSummary = authServiceClient.getUserSummary(targetUsername);
                if (userSummary != null) {
                    if (userSummary.getId() != null) targetUserId = userSummary.getId();
                    if (userSummary.getFullName() != null && !userSummary.getFullName().isBlank()) {
                        targetFullName = userSummary.getFullName().trim();
                    }
                }
            } else if (targetUserId != null) {
                UserSummaryDTO userSummary = authServiceClient.getUserSummaryById(targetUserId);
                if (userSummary != null) {
                    if (userSummary.getUsername() != null) targetUsername = userSummary.getUsername();
                    if (userSummary.getFullName() != null && !userSummary.getFullName().isBlank()) {
                        targetFullName = userSummary.getFullName().trim();
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[MEAL SERVICE] Failed to fetch user summary from Auth Service: {}", e.getMessage());
        }

        if (targetUsername == null || targetUsername.isBlank()) {
            throw new UnauthorizedException("Unauthorized: Authenticated username is required to log a meal");
        }
        if (targetUserId == null) {
            targetUserId = 0L;
        }

        // 2. Batch-fetch canonical food catalog entries (eliminates N+1 HTTP calls)
        Map<String, FoodItemDTO> foodCatalogByCode = fetchFoodCatalogBatch(request.getItems());

        LocalDateTime logTime = request.getLoggedAt() != null
                ? request.getLoggedAt()
                : LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));

        MealLog logEntity = MealLog.builder()
                .userId(targetUserId)
                .username(targetUsername)
                .mealType(request.getMealType() != null ? request.getMealType().toUpperCase() : "LUNCH")
                .loggedAt(logTime)
                .totalVolumeCm3(request.getTotalVolumeCm3() != null ? request.getTotalVolumeCm3() : BigDecimal.ZERO)
                .totalWeightG(request.getTotalWeightG() != null ? request.getTotalWeightG() : BigDecimal.ZERO)
                .totalKcal(request.getTotalKcal() != null ? request.getTotalKcal() : BigDecimal.ZERO)
                .totalProteinG(request.getTotalProteinG() != null ? request.getTotalProteinG() : BigDecimal.ZERO)
                .totalCarbG(request.getTotalCarbG() != null ? request.getTotalCarbG() : BigDecimal.ZERO)
                .totalFatG(request.getTotalFatG() != null ? request.getTotalFatG() : BigDecimal.ZERO)
                .arSnapshotUrl(request.getArSnapshotUrl() != null ? request.getArSnapshotUrl() : "")
                .userNotes(request.getUserNotes() != null ? request.getUserNotes() : "AR Volumetric Scan")
                .items(new ArrayList<>())
                .build();

        MealLog savedLog = mealLogRepository.save(logEntity);

        if (request.getItems() != null && !request.getItems().isEmpty()) {
            List<MealItem> itemsToSave = new ArrayList<>();
            BigDecimal computedTotalVol = BigDecimal.ZERO;
            BigDecimal computedTotalWeight = BigDecimal.ZERO;
            BigDecimal computedTotalKcal = BigDecimal.ZERO;
            BigDecimal computedTotalProtein = BigDecimal.ZERO;
            BigDecimal computedTotalCarb = BigDecimal.ZERO;
            BigDecimal computedTotalFat = BigDecimal.ZERO;
            boolean recalculatedAny = false;

            for (CreateMealItemRequestDTO itemDto : request.getItems()) {
                String code = itemDto.getFoodCode() != null ? itemDto.getFoodCode().trim().toUpperCase() : "UNKNOWN";
                FoodItemDTO canonicalFood = foodCatalogByCode.get(code);

                Long foodDensityId = (canonicalFood != null && canonicalFood.getId() != null)
                        ? canonicalFood.getId()
                        : null;
                boolean isExternal = (canonicalFood == null);
                String recognitionSource = normalizeRecognitionSource(
                        itemDto.getRecognitionSource(),
                        isExternal ? "GEMINI_EXTERNAL" : "YOLO_CATALOG"
                );
                boolean aiEstimated = isExternal
                        || Boolean.TRUE.equals(itemDto.getAiEstimated())
                        || "GEMINI_EXTERNAL".equals(recognitionSource);

                String foodName = itemDto.getFoodName();
                if ((foodName == null || foodName.isBlank()) && canonicalFood != null) {
                    foodName = canonicalFood.getDisplayName();
                }
                foodName = sanitizeFoodName(foodName, code);

                BigDecimal rawVol = itemDto.getRawVolumeCm3() != null ? itemDto.getRawVolumeCm3() : BigDecimal.ZERO;
                BigDecimal portionRatio = itemDto.getPortionRatio() != null ? itemDto.getPortionRatio() : BigDecimal.ONE;
                BigDecimal effVol = itemDto.getEffectiveVolumeCm3() != null
                        ? itemDto.getEffectiveVolumeCm3()
                        : rawVol.multiply(portionRatio).setScale(2, RoundingMode.HALF_UP);

                BigDecimal estWeight = itemDto.getEstimatedWeightG() != null ? itemDto.getEstimatedWeightG() : BigDecimal.ZERO;
                BigDecimal kcal = itemDto.getCalculatedKcal() != null ? itemDto.getCalculatedKcal() : BigDecimal.ZERO;
                BigDecimal protein = itemDto.getProteinG() != null ? itemDto.getProteinG() : BigDecimal.ZERO;
                BigDecimal carb = itemDto.getCarbG() != null ? itemDto.getCarbG() : BigDecimal.ZERO;
                BigDecimal fat = itemDto.getFatG() != null ? itemDto.getFatG() : BigDecimal.ZERO;

                // Server-side nutritional integrity calculation when canonical food & volume are available
                if (canonicalFood != null && effVol.compareTo(BigDecimal.ZERO) > 0 && canonicalFood.getDensityGPerCm3() != null) {
                    BigDecimal density = BigDecimal.valueOf(canonicalFood.getDensityGPerCm3());
                    estWeight = effVol.multiply(density).setScale(2, RoundingMode.HALF_UP);
                    BigDecimal factor = estWeight.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
                    if (canonicalFood.getKcalPer100g() != null) {
                        kcal = BigDecimal.valueOf(canonicalFood.getKcalPer100g()).multiply(factor).setScale(2, RoundingMode.HALF_UP);
                    }
                    if (canonicalFood.getProteinPer100g() != null) {
                        protein = BigDecimal.valueOf(canonicalFood.getProteinPer100g()).multiply(factor).setScale(2, RoundingMode.HALF_UP);
                    }
                    if (canonicalFood.getCarbPer100g() != null) {
                        carb = BigDecimal.valueOf(canonicalFood.getCarbPer100g()).multiply(factor).setScale(2, RoundingMode.HALF_UP);
                    }
                    if (canonicalFood.getFatPer100g() != null) {
                        fat = BigDecimal.valueOf(canonicalFood.getFatPer100g()).multiply(factor).setScale(2, RoundingMode.HALF_UP);
                    }
                    recalculatedAny = true;
                }

                computedTotalVol = computedTotalVol.add(effVol);
                computedTotalWeight = computedTotalWeight.add(estWeight);
                computedTotalKcal = computedTotalKcal.add(kcal);
                computedTotalProtein = computedTotalProtein.add(protein);
                computedTotalCarb = computedTotalCarb.add(carb);
                computedTotalFat = computedTotalFat.add(fat);

                itemsToSave.add(MealItem.builder()
                        .mealLog(savedLog)
                        .foodDensityId(foodDensityId)
                        .foodCode(code)
                        .foodName(foodName)
                        .rawVolumeCm3(rawVol)
                        .portionRatio(portionRatio)
                        .effectiveVolumeCm3(effVol)
                        .estimatedWeightG(estWeight)
                        .calculatedKcal(kcal)
                        .proteinG(protein)
                        .carbG(carb)
                        .fatG(fat)
                        .confidenceScore(itemDto.getConfidenceScore() != null ? itemDto.getConfidenceScore() : new BigDecimal("0.950"))
                        .recognitionSource(recognitionSource)
                        .aiEstimated(aiEstimated)
                        .build());
            }

            List<MealItem> savedItems = mealItemRepository.saveAll(itemsToSave);
            savedLog.setItems(savedItems);

            if (recalculatedAny) {
                savedLog.setTotalVolumeCm3(computedTotalVol);
                savedLog.setTotalWeightG(computedTotalWeight);
                savedLog.setTotalKcal(computedTotalKcal);
                savedLog.setTotalProteinG(computedTotalProtein);
                savedLog.setTotalCarbG(computedTotalCarb);
                savedLog.setTotalFatG(computedTotalFat);
                savedLog = mealLogRepository.save(savedLog);
            }
        }

        publishMealLoggedEvent(savedLog, "CREATED");
        Map<String, String> userFullNames = (targetFullName != null && !targetFullName.isBlank())
                ? Map.of(savedLog.getUsername().trim().toLowerCase(), targetFullName)
                : Collections.emptyMap();
        return mapToDTO(savedLog, foodCatalogByCode, userFullNames);
    }

    private void publishMealLoggedEvent(MealLog mealLog, String action) {
        if (eventPublisher == null || mealLog == null || mealLog.getUsername() == null) {
            return;
        }
        ZoneId vnZone = ZoneId.of("Asia/Ho_Chi_Minh");
        LocalDate logDate = mealLog.getLoggedAt() != null
                ? mealLog.getLoggedAt().toLocalDate()
                : LocalDate.now(vnZone);
        BigDecimal todayTotal = getTodayCalories(mealLog.getUsername());
        LocalDate today = LocalDate.now(vnZone);
        BigDecimal todayProtein = BigDecimal.ZERO;
        BigDecimal todayCarb = BigDecimal.ZERO;
        BigDecimal todayFat = BigDecimal.ZERO;
        try {
            List<Object[]> macroRows = mealLogRepository.sumTodayMacrosByUsernameAndDateRange(
                    mealLog.getUsername().trim(),
                    today.atStartOfDay(),
                    today.plusDays(1).atStartOfDay()
            );
            if (macroRows != null && !macroRows.isEmpty() && macroRows.get(0) != null) {
                Object[] row = macroRows.get(0);
                if (row.length >= 3) {
                    todayProtein = toScaledDecimal(row[0], 1);
                    todayCarb = toScaledDecimal(row[1], 1);
                    todayFat = toScaledDecimal(row[2], 1);
                }
            }
        } catch (Exception ex) {
            log.debug("[MEAL SERVICE] Could not aggregate today macros for event: {}", ex.getMessage());
        }

        List<String> foodCodes = mealLog.getItems() == null
                ? Collections.emptyList()
                : mealLog.getItems().stream()
                .map(MealItem::getFoodCode)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.toList());

        List<String> foodNames = mealLog.getItems() == null
                ? Collections.emptyList()
                : mealLog.getItems().stream()
                .map(MealItem::getFoodName)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.toList());
        if (foodNames.isEmpty() && mealLog.getUserNotes() != null && !mealLog.getUserNotes().isBlank()) {
            foodNames = List.of(mealLog.getUserNotes().trim());
        }

        eventPublisher.publishEvent(MealLoggedEvent.builder()
                .username(mealLog.getUsername())
                .userId(mealLog.getUserId())
                .mealLogId(mealLog.getId())
                .mealType(mealLog.getMealType())
                .action(action)
                .mealKcal(mealLog.getTotalKcal() != null ? mealLog.getTotalKcal() : BigDecimal.ZERO)
                .mealProteinG(mealLog.getTotalProteinG() != null ? mealLog.getTotalProteinG() : BigDecimal.ZERO)
                .mealCarbG(mealLog.getTotalCarbG() != null ? mealLog.getTotalCarbG() : BigDecimal.ZERO)
                .mealFatG(mealLog.getTotalFatG() != null ? mealLog.getTotalFatG() : BigDecimal.ZERO)
                .todayTotalKcal(todayTotal)
                .todayTotalProteinG(todayProtein)
                .todayTotalCarbG(todayCarb)
                .todayTotalFatG(todayFat)
                .logDate(logDate.toString())
                .foodCodes(foodCodes)
                .foodNames(foodNames)
                .build());
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getTodayCalories(String username) {
        if (username == null || username.isBlank()) return BigDecimal.ZERO;
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        LocalDateTime start = today.atStartOfDay();
        LocalDateTime end = today.plusDays(1).atStartOfDay();
        BigDecimal total = mealLogRepository.sumTotalKcalByUsernameAndDateRange(username.trim(), start, end);
        return total != null ? total : BigDecimal.ZERO;
    }

    @Override
    @Transactional(readOnly = true)
    public AdminSystemStatsResponseDTO getAdminSystemStats() {
        return getAdminSystemStats(7);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminSystemStatsResponseDTO getAdminSystemStats(int days) {
        int safeDays = Math.min(90, Math.max(1, days));
        ZoneId vnZone = ZoneId.of("Asia/Ho_Chi_Minh");
        LocalDate today = LocalDate.now(vnZone);
        LocalDate startDate = today.minusDays(safeDays - 1L);
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime sevenDaysStart = today.minusDays(6L).atStartOfDay();
        LocalDateTime windowStart = startDate.atStartOfDay();

        long totalLogs = mealLogRepository.count();
        long todayLogs = mealLogRepository.countByLoggedAtGreaterThanEqual(todayStart);
        BigDecimal avgRaw = mealLogRepository.findAverageTotalKcal();
        BigDecimal avgKcal = avgRaw != null
                ? avgRaw.setScale(1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        // 1. Auth service user analytics (with graceful fallback)
        long totalUsers = 0L;
        long activeUsersCount = 0L;
        long lockedUsersCount = 0L;
        long newUsersLast7Days = 0L;
        Map<String, Long> roleDistribution = new LinkedHashMap<>();
        Map<String, Long> fitnessGoalDistribution = new LinkedHashMap<>();
        List<LabelCountDTO> topHealthConditions = Collections.emptyList();
        List<LabelCountDTO> topAllergies = Collections.emptyList();
        Map<String, Long> dailyRegistrations = Collections.emptyMap();
        boolean authUp = false;

        try {
            UserAnalyticsSummaryDTO userStats = authServiceClient.getUserAnalyticsSummary(safeDays);
            if (userStats != null) {
                totalUsers = userStats.getTotalUsers();
                activeUsersCount = userStats.getActiveUsers();
                lockedUsersCount = userStats.getLockedUsers();
                newUsersLast7Days = userStats.getNewUsersLast7Days();
                if (userStats.getRoleDistribution() != null) roleDistribution = userStats.getRoleDistribution();
                if (userStats.getFitnessGoalDistribution() != null) fitnessGoalDistribution = userStats.getFitnessGoalDistribution();
                if (userStats.getTopHealthConditions() != null) topHealthConditions = userStats.getTopHealthConditions();
                if (userStats.getTopAllergies() != null) topAllergies = userStats.getTopAllergies();
                if (userStats.getDailyRegistrations() != null) dailyRegistrations = userStats.getDailyRegistrations();
                authUp = true;
            } else {
                Long userCount = authServiceClient.countActiveUsers();
                if (userCount != null && userCount >= 0) {
                    totalUsers = userCount;
                    activeUsersCount = userCount;
                    authUp = true;
                }
            }
        } catch (Exception ex) {
            log.warn("[MEAL SERVICE] Could not retrieve user analytics summary: {}", ex.getMessage());
        }

        // 2. Nutrition service counts
        long totalFoods = 0L;
        long totalTips = 0L;
        boolean nutritionUp = false;
        try {
            Map<String, Long> counts = nutritionServiceClient.getNutritionCounts();
            if (counts != null && !counts.isEmpty()) {
                totalFoods = counts.getOrDefault("totalFoods", 0L);
                totalTips = counts.getOrDefault("totalTips", 0L);
                nutritionUp = true;
            }
        } catch (Exception ex) {
            log.warn("[MEAL SERVICE] Could not retrieve nutrition counts: {}", ex.getMessage());
        }

        // 3. DAU / WAU combining meal logs and water logs
        Set<String> dauUsers = new HashSet<>();
        Set<String> wauUsers = new HashSet<>();
        List<String> mealDau = mealLogRepository.findDistinctActiveUsernamesSince(todayStart);
        if (mealDau != null) dauUsers.addAll(mealDau);
        List<String> mealWau = mealLogRepository.findDistinctActiveUsernamesSince(sevenDaysStart);
        if (mealWau != null) wauUsers.addAll(mealWau);

        BigDecimal waterGoalCompletionRate = BigDecimal.ZERO;
        if (dailyWaterIntakeRepository != null) {
            List<String> waterDau = dailyWaterIntakeRepository.findActiveWaterUsernamesSince(today);
            if (waterDau != null) dauUsers.addAll(waterDau);
            List<String> waterWau = dailyWaterIntakeRepository.findActiveWaterUsernamesSince(today.minusDays(6L));
            if (waterWau != null) wauUsers.addAll(waterWau);

            List<DailyWaterIntake> todayWater = dailyWaterIntakeRepository.findByLogDate(today);
            if (todayWater != null && !todayWater.isEmpty()) {
                long metGoal = todayWater.stream()
                        .filter(w -> w.getAmountMl() != null && w.getGoalMl() != null && w.getGoalMl() > 0 && w.getAmountMl() >= w.getGoalMl())
                        .count();
                waterGoalCompletionRate = BigDecimal.valueOf(metGoal * 100.0 / todayWater.size())
                        .setScale(1, RoundingMode.HALF_UP);
            }
        }

        // 4. AI Confidence & Top Scanned Foods
        Double avgConfRaw = mealItemRepository.findAverageConfidenceScore();
        BigDecimal avgAiConfidence = avgConfRaw != null
                ? BigDecimal.valueOf(avgConfRaw * 100.0).setScale(1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        long lowConfidenceCount = mealItemRepository.countByConfidenceScoreLessThan(new BigDecimal("0.700"));

        List<AdminSystemStatsResponseDTO.TopFoodStatDTO> topFoods = new ArrayList<>();
        List<Object[]> rawTopFoods = mealItemRepository.findTopScannedFoods(PageRequest.of(0, 8));
        if (rawTopFoods != null) {
            for (Object[] row : rawTopFoods) {
                topFoods.add(AdminSystemStatsResponseDTO.TopFoodStatDTO.builder()
                        .foodCode(row[0] != null ? String.valueOf(row[0]) : "UNKNOWN")
                        .foodName(row[1] != null ? String.valueOf(row[1]) : "Món ăn")
                        .scanCount(row[2] instanceof Number n ? n.longValue() : 0L)
                        .avgKcal(toScaledDecimal(row[3], 1))
                        .avgWeightG(toScaledDecimal(row[4], 1))
                        .build());
            }
        }

        // 5. Meal Type Distribution & Macro Averages
        Map<String, Long> mealTypeDist = new LinkedHashMap<>();
        mealTypeDist.put("BREAKFAST", 0L);
        mealTypeDist.put("LUNCH", 0L);
        mealTypeDist.put("DINNER", 0L);
        List<Object[]> rawMealTypes = mealLogRepository.countByMealType();
        if (rawMealTypes != null) {
            for (Object[] row : rawMealTypes) {
                if (row[0] != null && row[1] instanceof Number n) {
                    mealTypeDist.put(String.valueOf(row[0]).toUpperCase(), n.longValue());
                }
            }
        }

        AdminSystemStatsResponseDTO.MacroAverageDTO macroAvg = AdminSystemStatsResponseDTO.MacroAverageDTO.builder()
                .proteinG(BigDecimal.ZERO)
                .carbG(BigDecimal.ZERO)
                .fatG(BigDecimal.ZERO)
                .build();
        List<Object[]> rawMacros = mealLogRepository.findAverageMacros();
        if (rawMacros != null && !rawMacros.isEmpty() && rawMacros.get(0) != null) {
            Object[] row = rawMacros.get(0);
            macroAvg = AdminSystemStatsResponseDTO.MacroAverageDTO.builder()
                    .proteinG(toScaledDecimal(row[0], 1))
                    .carbG(toScaledDecimal(row[1], 1))
                    .fatG(toScaledDecimal(row[2], 1))
                    .build();
        }

        // 6. Daily Activity Trend (CQRS Projection-first O(days) lookup, with automatic live fallback)
        List<AdminSystemStatsResponseDTO.DailyTrendPointDTO> dailyTrend = new ArrayList<>();
        boolean projectionBacked = false;
        if (dailyAnalyticsProjectionService != null) {
            try {
                List<DailyMealAnalyticsProjection> projections = dailyAnalyticsProjectionService.getProjections(startDate, today);
                if (projections != null && !projections.isEmpty()) {
                    Map<String, DailyMealAnalyticsProjection> byDate = new HashMap<>();
                    for (DailyMealAnalyticsProjection p : projections) {
                        if (p.getStatDate() != null) {
                            byDate.put(p.getStatDate().toString(), p);
                        }
                    }
                    for (int i = 0; i < safeDays; i++) {
                        String dateKey = startDate.plusDays(i).toString();
                        DailyMealAnalyticsProjection p = byDate.get(dateKey);
                        long scans = p != null && p.getMealScans() != null ? p.getMealScans() : 0L;
                        BigDecimal dayAvgKcal = (p != null && scans > 0 && p.getTotalKcal() != null)
                                ? p.getTotalKcal().divide(BigDecimal.valueOf(scans), 1, RoundingMode.HALF_UP)
                                : BigDecimal.ZERO;
                        dailyTrend.add(AdminSystemStatsResponseDTO.DailyTrendPointDTO.builder()
                                .date(dateKey)
                                .mealScans(scans)
                                .newUsers(dailyRegistrations.getOrDefault(dateKey, 0L))
                                .avgKcal(dayAvgKcal)
                                .build());
                    }
                    projectionBacked = true;
                }
            } catch (Exception ex) {
                log.debug("[MEAL SERVICE] Daily projection read skipped, falling back to live aggregation: {}", ex.getMessage());
            }
        }

        if (!projectionBacked) {
            List<MealLog> windowLogs = mealLogRepository.findByLoggedAtGreaterThanEqual(windowStart);
            Map<String, List<MealLog>> logsByDate = new HashMap<>();
            if (windowLogs != null) {
                for (MealLog m : windowLogs) {
                    if (m.getLoggedAt() != null) {
                        String key = m.getLoggedAt().toLocalDate().toString();
                        logsByDate.computeIfAbsent(key, k -> new ArrayList<>()).add(m);
                    }
                }
            }

            for (int i = 0; i < safeDays; i++) {
                String dateKey = startDate.plusDays(i).toString();
                List<MealLog> dayLogs = logsByDate.getOrDefault(dateKey, Collections.emptyList());
                BigDecimal dayAvgKcal = BigDecimal.ZERO;
                if (!dayLogs.isEmpty()) {
                    BigDecimal sum = dayLogs.stream()
                            .map(m -> m.getTotalKcal() != null ? m.getTotalKcal() : BigDecimal.ZERO)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    dayAvgKcal = sum.divide(BigDecimal.valueOf(dayLogs.size()), 1, RoundingMode.HALF_UP);
                }
                dailyTrend.add(AdminSystemStatsResponseDTO.DailyTrendPointDTO.builder()
                        .date(dateKey)
                        .mealScans(dayLogs.size())
                        .newUsers(dailyRegistrations.getOrDefault(dateKey, 0L))
                        .avgKcal(dayAvgKcal)
                        .build());
            }
        }

        // 7. Chat stats
        long totalChatConversations = chatConversationRepository != null ? chatConversationRepository.count() : 0L;
        long totalChatMessages = chatMessageRepository != null ? chatMessageRepository.count() : 0L;

        // 8. Microservices Health Map
        Map<String, String> serviceHealth = new LinkedHashMap<>();
        serviceHealth.put("apiGateway", "UP");
        serviceHealth.put("authService", authUp ? "UP" : "DEGRADED");
        serviceHealth.put("nutritionService", nutritionUp ? "UP" : "DEGRADED");
        serviceHealth.put("mealService", "UP");
        serviceHealth.put("aiService", "UP");
        serviceHealth.put("database", "UP");

        return AdminSystemStatsResponseDTO.builder()
                .totalFoods(totalFoods)
                .totalMealLogs(totalLogs)
                .totalUsers(totalUsers)
                .totalTips(totalTips)
                .averageKcalPerMeal(avgKcal)
                .springBootStatus((authUp && nutritionUp) ? "UP" : "DEGRADED")
                .aiServiceStatus("UP")
                .databaseStatus("UP")
                .activeUsersCount(activeUsersCount)
                .lockedUsersCount(lockedUsersCount)
                .newUsersLast7Days(newUsersLast7Days)
                .dauCount(dauUsers.size())
                .wauCount(wauUsers.size())
                .todayMealLogs(todayLogs)
                .averageAiConfidence(avgAiConfidence)
                .lowConfidenceItemsCount(lowConfidenceCount)
                .waterGoalCompletionRate(waterGoalCompletionRate)
                .totalChatConversations(totalChatConversations)
                .totalChatMessages(totalChatMessages)
                .projectionBacked(projectionBacked)
                .dailyActivityTrend(dailyTrend)
                .topScannedFoods(topFoods)
                .mealTypeDistribution(mealTypeDist)
                .fitnessGoalDistribution(fitnessGoalDistribution)
                .roleDistribution(roleDistribution)
                .macroAverageBreakdown(macroAvg)
                .topHealthConditions(topHealthConditions)
                .topAllergies(topAllergies)
                .serviceHealth(serviceHealth)
                .build();
    }

    private BigDecimal toScaledDecimal(Object raw, int scale) {
        if (raw == null) return BigDecimal.ZERO;
        if (raw instanceof BigDecimal bd) return bd.setScale(scale, RoundingMode.HALF_UP);
        if (raw instanceof Number n) return BigDecimal.valueOf(n.doubleValue()).setScale(scale, RoundingMode.HALF_UP);
        return BigDecimal.ZERO;
    }

    private Map<String, FoodItemDTO> fetchFoodCatalogBatch(List<CreateMealItemRequestDTO> items) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyMap();
        }
        List<String> codes = items.stream()
                .map(CreateMealItemRequestDTO::getFoodCode)
                .filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toUpperCase())
                .distinct()
                .collect(Collectors.toList());
        return fetchFoodCatalogByCodes(codes);
    }

    private Map<String, FoodItemDTO> fetchFoodCatalogForLogs(List<MealLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return Collections.emptyMap();
        }
        List<String> codes = logs.stream()
                .filter(Objects::nonNull)
                .map(MealLog::getItems)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .map(MealItem::getFoodCode)
                .filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toUpperCase())
                .distinct()
                .collect(Collectors.toList());
        return fetchFoodCatalogByCodes(codes);
    }

    private Map<String, FoodItemDTO> fetchFoodCatalogByCodes(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            List<FoodItemDTO> resolved = nutritionServiceClient.getFoodsByCodes(codes);
            if (resolved == null || resolved.isEmpty()) {
                return Collections.emptyMap();
            }
            Map<String, FoodItemDTO> map = new HashMap<>();
            for (FoodItemDTO dto : resolved) {
                if (dto.getFoodCode() != null) {
                    map.put(dto.getFoodCode().trim().toUpperCase(), dto);
                }
            }
            return map;
        } catch (Exception ex) {
            log.warn("[MEAL SERVICE] Batch food lookup failed: {}", ex.getMessage());
            return Collections.emptyMap();
        }
    }

    private DateRange parseDateRange(String date) {
        if (date == null || date.trim().isEmpty()) {
            return new DateRange(null, null);
        }
        try {
            LocalDate localDate = LocalDate.parse(date.trim());
            return new DateRange(localDate.atStartOfDay(), localDate.plusDays(1).atStartOfDay());
        } catch (Exception e) {
            log.warn("Invalid date format: {}, expected YYYY-MM-DD", date);
            return new DateRange(null, null);
        }
    }

    private record DateRange(LocalDateTime start, LocalDateTime end) {}

    private Map<String, String> resolveUserFullNames(List<MealLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<String> distinctUsernames = logs.stream()
                .filter(Objects::nonNull)
                .map(MealLog::getUsername)
                .filter(u -> u != null && !u.isBlank())
                .map(String::trim)
                .collect(Collectors.toSet());

        Map<String, String> fullNames = new HashMap<>();
        for (String uname : distinctUsernames) {
            try {
                UserSummaryDTO summary = authServiceClient.getUserSummary(uname);
                if (summary != null && summary.getFullName() != null && !summary.getFullName().isBlank()) {
                    fullNames.put(uname.toLowerCase(), summary.getFullName().trim());
                } else {
                    fullNames.put(uname.toLowerCase(), uname);
                }
            } catch (Exception ex) {
                log.debug("[MEAL SERVICE] Could not resolve fullName for '{}': {}", uname, ex.getMessage());
                fullNames.put(uname.toLowerCase(), uname);
            }
        }
        return fullNames;
    }

    private MealLogResponseDTO mapToDTO(MealLog logEntity, Map<String, FoodItemDTO> foodMetadata) {
        return mapToDTO(logEntity, foodMetadata, Collections.emptyMap());
    }

    private MealLogResponseDTO mapToDTO(
            MealLog logEntity,
            Map<String, FoodItemDTO> foodMetadata,
            Map<String, String> userFullNames) {
        BigDecimal userWeight = BigDecimal.valueOf(65.0);
        int runMins = computeBurnMinutes(logEntity.getTotalKcal(), RUNNING_MET, userWeight);
        int walkMins = computeBurnMinutes(logEntity.getTotalKcal(), WALKING_MET, userWeight);

        Map<String, FoodItemDTO> safeMetadata = foodMetadata != null ? foodMetadata : Collections.emptyMap();
        List<MealItem> rawItems = logEntity.getItems() != null ? logEntity.getItems() : Collections.emptyList();
        List<MealItemResponseDTO> itemDTOs = rawItems.stream().map(item -> {
            String normalizedCode = item.getFoodCode() != null ? item.getFoodCode().trim().toUpperCase() : "";
            FoodItemDTO meta = safeMetadata.get(normalizedCode);
            String emoji = (meta != null && meta.getEmoji() != null && !meta.getEmoji().isBlank()) ? meta.getEmoji() : "🥗";
            String iconType = (meta != null && meta.getIconType() != null && !meta.getIconType().isBlank()) ? meta.getIconType() : "salad";
            String iconBgColor = (meta != null && meta.getIconBgColor() != null && !meta.getIconBgColor().isBlank()) ? meta.getIconBgColor() : "#FFEFE6";
            String iconColor = (meta != null && meta.getIconColor() != null && !meta.getIconColor().isBlank()) ? meta.getIconColor() : "#F37340";
            String category = (meta != null && meta.getCategory() != null && !meta.getCategory().isBlank()) ? meta.getCategory() : null;

            return MealItemResponseDTO.builder()
                    .id(item.getId())
                    .foodDensityId(item.getFoodDensityId())
                    .foodCode(item.getFoodCode())
                    .foodName(item.getFoodName())
                    .category(category)
                    .emoji(emoji)
                    .iconType(iconType)
                    .iconBgColor(iconBgColor)
                    .iconColor(iconColor)
                    .rawVolumeCm3(item.getRawVolumeCm3())
                    .portionRatio(item.getPortionRatio())
                    .effectiveVolumeCm3(item.getEffectiveVolumeCm3())
                    .estimatedWeightG(item.getEstimatedWeightG())
                    .calculatedKcal(item.getCalculatedKcal())
                    .proteinG(item.getProteinG())
                    .carbG(item.getCarbG())
                    .fatG(item.getFatG())
                    .confidenceScore(item.getConfidenceScore())
                    .recognitionSource(item.getRecognitionSource() != null ? item.getRecognitionSource() : "YOLO_CATALOG")
                    .aiEstimated(Boolean.TRUE.equals(item.getAiEstimated()))
                    .build();
        }).collect(Collectors.toList());

        String displayTime = logEntity.getLoggedAt() != null ? logEntity.getLoggedAt().format(DATE_FORMATTER) : "";
        String derivedFoodName = !rawItems.isEmpty()
                ? rawItems.stream()
                        .map(MealItem::getFoodName)
                        .filter(name -> name != null && !name.isBlank())
                        .collect(Collectors.joining(", "))
                : "Bữa ăn dinh dưỡng";

        String rawUsername = logEntity.getUsername() != null ? logEntity.getUsername().trim() : "";
        String resolvedFullName = (userFullNames != null && !rawUsername.isEmpty())
                ? userFullNames.getOrDefault(rawUsername.toLowerCase(), rawUsername)
                : rawUsername;

        return MealLogResponseDTO.builder()
                .id(logEntity.getId())
                .userId(logEntity.getUserId())
                .username(logEntity.getUsername())
                .userFullName(resolvedFullName)
                .mealType(logEntity.getMealType())
                .foodName(derivedFoodName)
                .loggedAt(logEntity.getLoggedAt())
                .loggedAtDisplay(displayTime)
                .totalVolumeCm3(logEntity.getTotalVolumeCm3())
                .totalWeightG(logEntity.getTotalWeightG())
                .totalKcal(logEntity.getTotalKcal())
                .totalProteinG(logEntity.getTotalProteinG())
                .totalCarbG(logEntity.getTotalCarbG())
                .totalFatG(logEntity.getTotalFatG())
                .arSnapshotUrl(logEntity.getArSnapshotUrl())
                .userNotes(logEntity.getUserNotes())
                .runningMinutesNeeded(runMins)
                .walkingMinutesNeeded(walkMins)
                .items(itemDTOs)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExternalFoodDiscoveryDTO> getExternalFoodDiscoveries(int limit) {
        int safeLimit = Math.min(50, Math.max(1, limit));
        List<Object[]> rows = mealItemRepository.findExternalFoodDiscoveries(PageRequest.of(0, safeLimit));
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }

        // Batch-check which discovered food codes (raw or without CUSTOM_ prefix) already exist in canonical catalog
        List<String> lookupCodes = new ArrayList<>();
        for (Object[] r : rows) {
            if (r[0] == null) continue;
            String rawCode = r[0].toString().trim().toUpperCase();
            if (!rawCode.isEmpty()) {
                lookupCodes.add(rawCode);
                if (rawCode.startsWith("CUSTOM_")) {
                    lookupCodes.add(rawCode.substring("CUSTOM_".length()));
                } else if (rawCode.startsWith("AI_")) {
                    lookupCodes.add(rawCode.substring("AI_".length()));
                }
            }
        }

        Set<String> existingCatalogCodes = new HashSet<>();
        if (!lookupCodes.isEmpty()) {
            try {
                List<FoodItemDTO> existing = nutritionServiceClient.getFoodsByCodes(lookupCodes);
                if (existing != null) {
                    existing.stream()
                            .filter(Objects::nonNull)
                            .map(FoodItemDTO::getFoodCode)
                            .filter(Objects::nonNull)
                            .map(c -> c.trim().toUpperCase())
                            .forEach(existingCatalogCodes::add);
                }
            } catch (Exception ex) {
                log.warn("[MEAL SERVICE] Could not verify catalog overlap for external food discoveries: {}", ex.getMessage());
            }
        }

        List<ExternalFoodDiscoveryDTO> result = new ArrayList<>();
        for (Object[] r : rows) {
            String rawCode = r[0] != null ? r[0].toString().trim().toUpperCase() : "CUSTOM_UNKNOWN";
            String displayName = r[1] != null ? r[1].toString().trim() : rawCode;
            long scanCount = r[2] instanceof Number n ? n.longValue() : 0L;
            long uniqueUsers = r[3] instanceof Number n ? n.longValue() : 0L;
            BigDecimal avgKcal = toScaledDecimal(r[4], 1);
            BigDecimal avgWeight = toScaledDecimal(r[5], 1);
            BigDecimal avgVol = toScaledDecimal(r[6], 1);
            BigDecimal avgP = toScaledDecimal(r[7], 2);
            BigDecimal avgC = toScaledDecimal(r[8], 2);
            BigDecimal avgF = toScaledDecimal(r[9], 2);
            LocalDateTime lastScanned = r[10] instanceof LocalDateTime ldt ? ldt : null;

            BigDecimal divisor100 = avgWeight.compareTo(BigDecimal.ZERO) > 0
                    ? avgWeight
                    : BigDecimal.valueOf(100);
            BigDecimal kcal100 = avgKcal.multiply(BigDecimal.valueOf(100))
                    .divide(divisor100, 1, RoundingMode.HALF_UP);
            BigDecimal p100 = avgP.multiply(BigDecimal.valueOf(100))
                    .divide(divisor100, 2, RoundingMode.HALF_UP);
            BigDecimal c100 = avgC.multiply(BigDecimal.valueOf(100))
                    .divide(divisor100, 2, RoundingMode.HALF_UP);
            BigDecimal f100 = avgF.multiply(BigDecimal.valueOf(100))
                    .divide(divisor100, 2, RoundingMode.HALF_UP);
            BigDecimal density = (avgVol.compareTo(BigDecimal.ZERO) > 0 && avgWeight.compareTo(BigDecimal.ZERO) > 0)
                    ? avgWeight.divide(avgVol, 3, RoundingMode.HALF_UP)
                        .max(new BigDecimal("0.250"))
                        .min(new BigDecimal("1.500"))
                    : BigDecimal.ONE;

            String strippedCode = rawCode.startsWith("CUSTOM_")
                    ? rawCode.substring("CUSTOM_".length())
                    : (rawCode.startsWith("AI_") ? rawCode.substring("AI_".length()) : rawCode);
            boolean alreadyInCatalog = existingCatalogCodes.contains(rawCode)
                    || existingCatalogCodes.contains(strippedCode);

            result.add(ExternalFoodDiscoveryDTO.builder()
                    .foodCode(rawCode)
                    .suggestedDisplayName(displayName)
                    .scanCount(scanCount)
                    .uniqueUsersCount(uniqueUsers)
                    .avgKcal(avgKcal)
                    .avgWeightG(avgWeight)
                    .avgVolumeCm3(avgVol)
                    .avgDensityGramsPerCm3(density)
                    .avgKcalPer100g(kcal100.min(new BigDecimal("900.0")))
                    .avgProteinPer100g(p100.min(new BigDecimal("100.00")))
                    .avgCarbPer100g(c100.min(new BigDecimal("100.00")))
                    .avgFatPer100g(f100.min(new BigDecimal("100.00")))
                    .lastScannedAt(lastScanned)
                    .alreadyInCatalog(alreadyInCatalog)
                    .build());
        }

        return result;
    }

    private static String normalizeRecognitionSource(String raw, String fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String upper = raw.trim().toUpperCase();
        return switch (upper) {
            case "YOLO_CATALOG", "GEMINI_CATALOG", "GEMINI_EXTERNAL", "USER_CUSTOM" -> upper;
            default -> fallback;
        };
    }

    private static String sanitizeFoodName(String raw, String fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String cleaned = raw.replaceAll("(?is)<(script|style)\\b[^>]*>.*?</\\1>", " ")
                .replaceAll("<[^>]+>", "")
                .replaceAll("[\\p{Cntrl}]", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (cleaned.isEmpty()) return fallback;
        return cleaned.length() > 120 ? cleaned.substring(0, 120) : cleaned;
    }

    private int computeBurnMinutes(BigDecimal calories, BigDecimal met, BigDecimal userWeight) {
        if (calories == null || calories.compareTo(BigDecimal.ZERO) <= 0) return 0;
        BigDecimal calPerMin = met.multiply(BigDecimal.valueOf(3.5))
                .multiply(userWeight)
                .divide(BigDecimal.valueOf(200), 4, RoundingMode.HALF_UP);
        if (calPerMin.compareTo(BigDecimal.ZERO) <= 0) return 0;
        return calories.divide(calPerMin, 0, RoundingMode.HALF_UP).intValue();
    }
}
