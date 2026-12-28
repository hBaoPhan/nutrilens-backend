package com.nutrilens.meal.event;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.event.KafkaTopics;
import com.nutrilens.common.event.MealLoggedEvent;
import com.nutrilens.common.event.WaterUpdatedEvent;
import com.nutrilens.meal.client.AuthServiceClient;
import com.nutrilens.meal.client.NutritionServiceClient;
import com.nutrilens.meal.entity.UserClinicalNotification;
import com.nutrilens.meal.repository.MealLogRepository;
import com.nutrilens.meal.repository.UserClinicalNotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Event-driven clinical safety, daily goal, and activity streak notification engine.
 * Consumes {@link KafkaTopics#MEAL_LOGGED} and {@link KafkaTopics#WATER_UPDATED} on an independent
 * consumer group so user-facing alerts never slow down meal or water logging APIs.
 */
@Component
@ConditionalOnProperty(name = "nutrilens.kafka.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class ClinicalNotificationConsumer {

    private static final String CONSUMER_KEY = "clinical-notification";
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Set<Integer> STREAK_MILESTONES = Set.of(3, 7, 14, 30);

    private final UserClinicalNotificationRepository notificationRepository;
    private final MealLogRepository mealLogRepository;
    private final AuthServiceClient authServiceClient;
    private final NutritionServiceClient nutritionServiceClient;
    private final MealKafkaIdempotencyStore idempotencyStore;

    @KafkaListener(
            topics = KafkaTopics.MEAL_LOGGED,
            groupId = "${nutrilens.meal.clinical-consumer-group:meal-clinical-notification-group}"
    )
    public void onMealLogged(MealLoggedEvent event) {
        if (event == null || event.getUsername() == null || event.getUsername().isBlank()) {
            return;
        }
        if (!"CREATED".equalsIgnoreCase(event.getAction())) {
            return;
        }
        if (!idempotencyStore.claimIfNew(CONSUMER_KEY, event.getEventId())) {
            log.debug("[CLINICAL NOTIF] Skipping duplicate meal eventId={}", event.getEventId());
            return;
        }

        try {
            String username = event.getUsername().trim();
            String logDate = (event.getLogDate() != null && !event.getLogDate().isBlank())
                    ? event.getLogDate().trim()
                    : LocalDate.now(VN_ZONE).toString();

            UserSummaryDTO user = fetchUserSafe(username);
            if (user != null) {
                evaluateClinicalRisks(event, user, username);
                evaluateCalorieGoalExceeded(event, user, username, logDate);
            }
            evaluateStreakMilestone(event, username, logDate);
        } catch (RuntimeException ex) {
            idempotencyStore.releaseClaim(CONSUMER_KEY, event.getEventId());
            throw ex;
        }
    }

    @KafkaListener(
            topics = KafkaTopics.WATER_UPDATED,
            groupId = "${nutrilens.meal.clinical-consumer-group:meal-clinical-notification-group}"
    )
    public void onWaterUpdated(WaterUpdatedEvent event) {
        if (event == null || event.getUsername() == null || event.getUsername().isBlank()) {
            return;
        }
        if (!idempotencyStore.claimIfNew(CONSUMER_KEY, event.getEventId())) {
            log.debug("[CLINICAL NOTIF] Skipping duplicate water eventId={}", event.getEventId());
            return;
        }

        try {
            int amount = event.getAmountMl() != null ? event.getAmountMl() : 0;
            int goal = event.getGoalMl() != null ? event.getGoalMl() : 0;
            if (goal <= 0 || amount < goal) {
                return;
            }

            String username = event.getUsername().trim();
            String logDate = (event.getLogDate() != null && !event.getLogDate().isBlank())
                    ? event.getLogDate().trim()
                    : LocalDate.now(VN_ZONE).toString();

            String dedupKey = "water-goal:" + username.toLowerCase() + ":" + logDate;
            if (!idempotencyStore.claimDedupWindow(dedupKey, Duration.ofHours(24))) {
                return;
            }

            saveNotification(
                    event.getUserId(),
                    username,
                    UserClinicalNotification.TYPE_WATER_GOAL_ACHIEVED,
                    UserClinicalNotification.SEVERITY_INFO,
                    "Hoàn thành mục tiêu nước hôm nay!",
                    String.format("Tuyệt vời! Bạn đã uống đủ %d / %d ml nước trong ngày %s.", amount, goal, logDate),
                    null
            );
        } catch (RuntimeException ex) {
            idempotencyStore.releaseClaim(CONSUMER_KEY, event.getEventId());
            throw ex;
        }
    }

    private void evaluateClinicalRisks(MealLoggedEvent event, UserSummaryDTO user, String username) {
        Set<String> userConditions = parseNormalizedCodes(user.getHealthConditions());
        Set<String> userAllergies = parseNormalizedCodes(user.getAllergies());
        if (userConditions.isEmpty() && userAllergies.isEmpty()) {
            return;
        }

        List<String> alerts = new ArrayList<>();
        boolean critical = false;

        // 1. Check food catalog allergenTags & conditionRisks
        List<String> foodCodes = event.getFoodCodes();
        if (foodCodes != null && !foodCodes.isEmpty()) {
            try {
                List<FoodItemDTO> foods = nutritionServiceClient.getFoodsByCodes(foodCodes);
                if (foods != null) {
                    for (FoodItemDTO food : foods) {
                        if (food == null) continue;
                        Set<String> foodAllergens = parseNormalizedCodes(food.getAllergenTags());
                        Set<String> matchedAllergens = intersection(userAllergies, foodAllergens);
                        if (!matchedAllergens.isEmpty()) {
                            critical = true;
                            alerts.add(String.format("Món '%s' chứa dị nguyên cần tránh (%s).",
                                    food.getDisplayName(), String.join(", ", matchedAllergens)));
                        }

                        Set<String> foodRisks = parseNormalizedCodes(food.getConditionRisks());
                        Set<String> matchedConditions = intersection(userConditions, foodRisks);
                        if (!matchedConditions.isEmpty()) {
                            alerts.add(String.format("Món '%s' có lưu ý cho bệnh lý nền (%s).",
                                    food.getDisplayName(), String.join(", ", matchedConditions)));
                        }
                    }
                }
            } catch (Exception ex) {
                log.debug("[CLINICAL NOTIF] Food metadata lookup skipped: {}", ex.getMessage());
            }
        }

        // 2. Macro-level clinical guardrails (e.g., high carb for DIABETES, high fat for HYPERTENSION/DYSLIPIDEMIA)
        BigDecimal mealCarb = event.getMealCarbG() != null ? event.getMealCarbG() : BigDecimal.ZERO;
        BigDecimal mealFat = event.getMealFatG() != null ? event.getMealFatG() : BigDecimal.ZERO;

        if (userConditions.contains("DIABETES") && mealCarb.compareTo(new BigDecimal("75")) > 0) {
            critical = true;
            alerts.add(String.format("Bữa ăn có lượng tinh bột cao (%.0fg Carb) — cần theo dõi đường huyết sau ăn.",
                    mealCarb.doubleValue()));
        }
        if ((userConditions.contains("HYPERTENSION") || userConditions.contains("DYSLIPIDEMIA"))
                && mealFat.compareTo(new BigDecimal("35")) > 0) {
            alerts.add(String.format("Bữa ăn có hàm lượng chất béo cao (%.0fg Fat) — nên cân đối bữa tiếp theo nhẹ hơn.",
                    mealFat.doubleValue()));
        }

        if (alerts.isEmpty()) {
            return;
        }

        String severity = critical
                ? UserClinicalNotification.SEVERITY_CRITICAL
                : UserClinicalNotification.SEVERITY_WARNING;
        String title = critical
                ? "Cảnh báo lâm sàng / dị ứng bữa ăn"
                : "Lưu ý dinh dưỡng theo hồ sơ sức khỏe";
        String combined = String.join(" ", alerts);
        if (combined.length() > 495) {
            combined = combined.substring(0, 492) + "...";
        }

        saveNotification(
                event.getUserId() != null ? event.getUserId() : user.getId(),
                username,
                UserClinicalNotification.TYPE_CLINICAL_RISK_ALERT,
                severity,
                title,
                combined,
                event.getMealLogId()
        );
    }

    private void evaluateCalorieGoalExceeded(
            MealLoggedEvent event,
            UserSummaryDTO user,
            String username,
            String logDate) {
        Integer goal = user.getDailyCalorieGoal();
        BigDecimal todayTotal = event.getTodayTotalKcal();
        if (goal == null || goal <= 0 || todayTotal == null) {
            return;
        }

        BigDecimal threshold = BigDecimal.valueOf(goal).multiply(new BigDecimal("1.15"));
        if (todayTotal.compareTo(threshold) <= 0) {
            return;
        }

        String dedupKey = "cal-exceed:" + username.toLowerCase() + ":" + logDate;
        if (!idempotencyStore.claimDedupWindow(dedupKey, Duration.ofHours(24))) {
            return;
        }

        int pct = todayTotal.multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(goal), 0, RoundingMode.HALF_UP)
                .intValue();
        saveNotification(
                event.getUserId() != null ? event.getUserId() : user.getId(),
                username,
                UserClinicalNotification.TYPE_CALORIE_GOAL_EXCEEDED,
                UserClinicalNotification.SEVERITY_WARNING,
                "Đã vượt ngưỡng calo mục tiêu trong ngày",
                String.format("Tổng năng lượng hôm nay đạt %.0f / %d kcal (%d%% mục tiêu). Gợi ý tăng vận động nhẹ hoặc điều chỉnh bữa tiếp theo.",
                        todayTotal.doubleValue(), goal, pct),
                event.getMealLogId()
        );
    }

    private void evaluateStreakMilestone(MealLoggedEvent event, String username, String logDate) {
        LocalDate anchorDate;
        try {
            anchorDate = LocalDate.parse(logDate);
        } catch (Exception ignored) {
            anchorDate = LocalDate.now(VN_ZONE);
        }

        List<LocalDateTime> timestamps = mealLogRepository.findLoggedTimestampsByUsernameSince(
                username, anchorDate.minusDays(35).atStartOfDay());
        if (timestamps == null || timestamps.isEmpty()) {
            return;
        }

        Set<LocalDate> activeDates = timestamps.stream()
                .filter(Objects::nonNull)
                .map(LocalDateTime::toLocalDate)
                .collect(Collectors.toSet());

        int streak = 0;
        LocalDate cursor = anchorDate;
        while (activeDates.contains(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }

        if (!STREAK_MILESTONES.contains(streak)) {
            return;
        }

        String dedupKey = "streak:" + username.toLowerCase() + ":" + streak + ":" + logDate;
        if (!idempotencyStore.claimDedupWindow(dedupKey, Duration.ofHours(48))) {
            return;
        }

        saveNotification(
                event.getUserId(),
                username,
                UserClinicalNotification.TYPE_STREAK_MILESTONE,
                UserClinicalNotification.SEVERITY_INFO,
                String.format("Chúc mừng chuỗi %d ngày liên tiếp!", streak),
                String.format("Bạn đã duy trì ghi nhận bữa ăn %d ngày liên tục cùng AR-NutriLens. Hãy tiếp tục giữ vững phong độ!", streak),
                event.getMealLogId()
        );
    }

    private UserSummaryDTO fetchUserSafe(String username) {
        try {
            return authServiceClient.getUserSummary(username);
        } catch (Exception ex) {
            log.debug("[CLINICAL NOTIF] Could not fetch user profile for '{}': {}", username, ex.getMessage());
            return null;
        }
    }

    private void saveNotification(
            Long userId,
            String username,
            String type,
            String severity,
            String title,
            String message,
            Long referenceId) {
        UserClinicalNotification entity = UserClinicalNotification.builder()
                .userId(userId)
                .username(username)
                .notificationType(type)
                .severity(severity)
                .title(title)
                .message(message)
                .referenceId(referenceId)
                .isRead(false)
                .createdAt(LocalDateTime.now())
                .build();
        notificationRepository.save(entity);
        log.info("[CLINICAL NOTIF] Created {} ({}) for user='{}'", type, severity, username);
    }

    private static Set<String> parseNormalizedCodes(String csv) {
        if (csv == null || csv.isBlank()) {
            return Collections.emptySet();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.contains(":") ? s.substring(0, s.indexOf(':')).trim() : s)
                .map(String::toUpperCase)
                .collect(Collectors.toSet());
    }

    private static Set<String> intersection(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String item : a) {
            if (b.contains(item)) {
                result.add(item);
            }
        }
        return result;
    }
}
