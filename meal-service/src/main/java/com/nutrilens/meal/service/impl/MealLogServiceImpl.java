package com.nutrilens.meal.service.impl;

import com.nutrilens.common.dto.response.FoodItemDTO;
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
import com.nutrilens.meal.dto.MealItemResponseDTO;
import com.nutrilens.meal.dto.MealLogResponseDTO;
import com.nutrilens.meal.dto.UpdateMealLogRequestDTO;
import com.nutrilens.meal.entity.MealItem;
import com.nutrilens.meal.entity.MealLog;
import com.nutrilens.meal.repository.MealItemRepository;
import com.nutrilens.meal.repository.MealLogRepository;
import com.nutrilens.meal.service.MealLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
        return logs.stream().map(l -> mapToDTO(l, foodMetadata)).collect(Collectors.toList());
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
        return logs.map(l -> mapToDTO(l, foodMetadata));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MealLogResponseDTO> getFilteredMealLogs(String username, String date, String mealType) {
        DateRange range = parseDateRange(date);
        String cleanUsername = (username != null && !username.trim().isEmpty()) ? username.trim() : null;
        String cleanMealType = (mealType != null && !mealType.trim().isEmpty() && !mealType.equalsIgnoreCase("ALL")) ? mealType.trim() : null;

        List<MealLog> logs = mealLogRepository.findFiltered(cleanUsername, range.start, range.end, cleanMealType);
        Map<String, FoodItemDTO> foodMetadata = fetchFoodCatalogForLogs(logs);
        return logs.stream().map(l -> mapToDTO(l, foodMetadata)).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<MealLogResponseDTO> getFilteredMealLogs(String username, String date, String mealType, Pageable pageable) {
        DateRange range = parseDateRange(date);
        String cleanUsername = (username != null && !username.trim().isEmpty()) ? username.trim() : null;
        String cleanMealType = (mealType != null && !mealType.trim().isEmpty() && !mealType.equalsIgnoreCase("ALL")) ? mealType.trim() : null;

        Page<MealLog> logs = mealLogRepository.findFiltered(cleanUsername, range.start, range.end, cleanMealType, pageable);
        Map<String, FoodItemDTO> foodMetadata = fetchFoodCatalogForLogs(logs.getContent());
        return logs.map(l -> mapToDTO(l, foodMetadata));
    }

    @Override
    @Transactional(readOnly = true)
    public MealLogResponseDTO getMealLogById(Long id) {
        MealLog mealLog = mealLogRepository.findWithItemsById(id)
                .orElseThrow(() -> new EntityNotFoundException("Meal log not found with ID: " + id));
        Map<String, FoodItemDTO> foodMetadata = fetchFoodCatalogForLogs(List.of(mealLog));
        return mapToDTO(mealLog, foodMetadata);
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
        return mapToDTO(updated, fetchFoodCatalogForLogs(List.of(updated)));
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

        try {
            if (targetUsername != null && !targetUsername.isBlank()) {
                UserSummaryDTO userSummary = authServiceClient.getUserSummary(targetUsername);
                if (userSummary != null && userSummary.getId() != null) {
                    targetUserId = userSummary.getId();
                }
            } else if (targetUserId != null) {
                UserSummaryDTO userSummary = authServiceClient.getUserSummaryById(targetUserId);
                if (userSummary != null && userSummary.getUsername() != null) {
                    targetUsername = userSummary.getUsername();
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

        // 2. Batch-fetch canonical food catalog entries (eliminates N+1 Feign calls)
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

                Long foodDensityId = (canonicalFood != null && canonicalFood.getId() != null) ? canonicalFood.getId() : 1L;
                String foodName = itemDto.getFoodName();
                if ((foodName == null || foodName.isBlank()) && canonicalFood != null) {
                    foodName = canonicalFood.getDisplayName();
                }
                if (foodName == null || foodName.isBlank()) {
                    foodName = code;
                }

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
        return mapToDTO(savedLog, foodCatalogByCode);
    }

    private void publishMealLoggedEvent(MealLog mealLog, String action) {
        if (eventPublisher == null || mealLog == null || mealLog.getUsername() == null) {
            return;
        }
        LocalDate logDate = mealLog.getLoggedAt() != null
                ? mealLog.getLoggedAt().toLocalDate()
                : LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        BigDecimal todayTotal = getTodayCalories(mealLog.getUsername());
        List<String> foodCodes = mealLog.getItems() == null
                ? Collections.emptyList()
                : mealLog.getItems().stream()
                .map(MealItem::getFoodCode)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.toList());

        eventPublisher.publishEvent(MealLoggedEvent.builder()
                .username(mealLog.getUsername())
                .userId(mealLog.getUserId())
                .mealLogId(mealLog.getId())
                .mealType(mealLog.getMealType())
                .action(action)
                .mealKcal(mealLog.getTotalKcal() != null ? mealLog.getTotalKcal() : BigDecimal.ZERO)
                .todayTotalKcal(todayTotal)
                .logDate(logDate.toString())
                .foodCodes(foodCodes)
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
        long totalLogs = mealLogRepository.count();
        BigDecimal avgRaw = mealLogRepository.findAverageTotalKcal();
        BigDecimal avgKcal = avgRaw != null
                ? avgRaw.setScale(1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        long totalUsers = 0L;
        boolean authUp = false;
        try {
            Long userCount = authServiceClient.countActiveUsers();
            if (userCount != null && userCount >= 0) {
                totalUsers = userCount;
                authUp = true;
            }
        } catch (Exception ex) {
            log.warn("[MEAL SERVICE] Could not retrieve active user count: {}", ex.getMessage());
        }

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

        return AdminSystemStatsResponseDTO.builder()
                .totalFoods(totalFoods)
                .totalMealLogs(totalLogs)
                .totalUsers(totalUsers)
                .totalTips(totalTips)
                .averageKcalPerMeal(avgKcal)
                .springBootStatus((authUp && nutritionUp) ? "UP" : "DEGRADED")
                .aiServiceStatus("UP")
                .databaseStatus("UP")
                .build();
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

    private MealLogResponseDTO mapToDTO(MealLog logEntity, Map<String, FoodItemDTO> foodMetadata) {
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
                    .build();
        }).collect(Collectors.toList());

        String displayTime = logEntity.getLoggedAt() != null ? logEntity.getLoggedAt().format(DATE_FORMATTER) : "";
        String derivedFoodName = !rawItems.isEmpty()
                ? rawItems.stream()
                        .map(MealItem::getFoodName)
                        .filter(name -> name != null && !name.isBlank())
                        .collect(Collectors.joining(", "))
                : "Bữa ăn dinh dưỡng";

        return MealLogResponseDTO.builder()
                .id(logEntity.getId())
                .userId(logEntity.getUserId())
                .username(logEntity.getUsername())
                .userFullName(logEntity.getUsername())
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

    private int computeBurnMinutes(BigDecimal calories, BigDecimal met, BigDecimal userWeight) {
        if (calories == null || calories.compareTo(BigDecimal.ZERO) <= 0) return 0;
        BigDecimal calPerMin = met.multiply(BigDecimal.valueOf(3.5))
                .multiply(userWeight)
                .divide(BigDecimal.valueOf(200), 4, RoundingMode.HALF_UP);
        if (calPerMin.compareTo(BigDecimal.ZERO) <= 0) return 0;
        return calories.divide(calPerMin, 0, RoundingMode.HALF_UP).intValue();
    }
}
