package com.nutrilens.meal.job;

import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.event.EmailNotificationEvent;
import com.nutrilens.meal.client.AuthServiceClient;
import com.nutrilens.meal.entity.DailyWaterIntake;
import com.nutrilens.meal.entity.MealLog;
import com.nutrilens.meal.event.MealKafkaEventPublisher;
import com.nutrilens.meal.repository.DailyWaterIntakeRepository;
import com.nutrilens.meal.repository.MealLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Generates weekly nutrition summaries every Sunday evening (when enabled) and publishes
 * {@link EmailNotificationEvent} messages to Kafka so {@code auth-service} dispatches them via Brevo
 * without coupling {@code meal-service} to email credentials.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WeeklyDigestSchedulerJob {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("dd/MM");

    private final MealLogRepository mealLogRepository;
    private final DailyWaterIntakeRepository waterRepository;
    private final AuthServiceClient authServiceClient;

    @Autowired(required = false)
    private MealKafkaEventPublisher kafkaEventPublisher;

    @Value("${nutrilens.digest.enabled:false}")
    private boolean weeklyDigestEnabled = false;

    public void setKafkaEventPublisher(MealKafkaEventPublisher kafkaEventPublisher) {
        this.kafkaEventPublisher = kafkaEventPublisher;
    }

    @Scheduled(cron = "${nutrilens.digest.weekly-cron:0 0 20 * * SUN}", zone = "Asia/Ho_Chi_Minh")
    public void runScheduledWeeklyDigest() {
        if (!weeklyDigestEnabled) {
            return;
        }
        int dispatched = dispatchWeeklyDigest(null);
        log.info("[WEEKLY DIGEST] Scheduled job dispatched {} digest email events", dispatched);
    }

    /**
     * Aggregates past 7 days of nutrition metrics and publishes weekly digest events to Kafka.
     *
     * @param targetUsername optional specific username (null/blank processes all active users from the past 7 days)
     * @return number of email events enqueued
     */
    public int dispatchWeeklyDigest(String targetUsername) {
        if (kafkaEventPublisher == null) {
            log.warn("[WEEKLY DIGEST] Kafka publisher unavailable; skipping digest dispatch");
            return 0;
        }

        LocalDate today = LocalDate.now(VN_ZONE);
        LocalDate weekStart = today.minusDays(6);
        LocalDateTime startTs = weekStart.atStartOfDay();
        LocalDateTime endTs = today.plusDays(1).atStartOfDay();
        String weekRange = weekStart.format(SHORT_DATE) + " - " + today.format(SHORT_DATE);

        List<String> usernames;
        if (targetUsername != null && !targetUsername.isBlank()) {
            usernames = List.of(targetUsername.trim());
        } else {
            List<String> active = mealLogRepository.findDistinctActiveUsernamesSince(startTs);
            usernames = active != null ? active : Collections.emptyList();
        }

        int queued = 0;
        for (String uname : usernames) {
            if (uname == null || uname.isBlank()) {
                continue;
            }
            try {
                UserSummaryDTO user = authServiceClient.getUserSummary(uname);
                if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
                    continue;
                }

                List<MealLog> logs = mealLogRepository.findByUsernameAndLoggedAtBetween(uname, startTs, endTs);
                int mealCount = logs != null ? logs.size() : 0;

                BigDecimal totalKcal = BigDecimal.ZERO;
                BigDecimal totalProtein = BigDecimal.ZERO;
                Set<LocalDate> activeDates = new HashSet<>();
                if (logs != null) {
                    for (MealLog m : logs) {
                        if (m.getTotalKcal() != null) totalKcal = totalKcal.add(m.getTotalKcal());
                        if (m.getTotalProteinG() != null) totalProtein = totalProtein.add(m.getTotalProteinG());
                        if (m.getLoggedAt() != null) activeDates.add(m.getLoggedAt().toLocalDate());
                    }
                }

                int activeDays = Math.max(1, activeDates.size());
                BigDecimal avgDailyKcal = totalKcal.divide(BigDecimal.valueOf(activeDays), 0, RoundingMode.HALF_UP);
                BigDecimal avgProteinG = totalProtein.divide(BigDecimal.valueOf(activeDays), 1, RoundingMode.HALF_UP);

                long waterGoalDays = countWaterGoalDays(uname, weekStart, today);
                int streakDays = computeStreak(uname, today);
                int dailyGoal = user.getDailyCalorieGoal() != null && user.getDailyCalorieGoal() > 0
                        ? user.getDailyCalorieGoal()
                        : 2000;

                EmailNotificationEvent event = EmailNotificationEvent.builder()
                        .notificationType(EmailNotificationEvent.TYPE_WEEKLY_NUTRITION_DIGEST)
                        .recipientEmail(user.getEmail())
                        .recipientName(user.getFullName() != null ? user.getFullName() : user.getUsername())
                        .username(user.getUsername())
                        .templateData(Map.of(
                                "weekRange", weekRange,
                                "mealCount", String.valueOf(mealCount),
                                "avgDailyKcal", avgDailyKcal.toPlainString(),
                                "dailyGoalKcal", String.valueOf(dailyGoal),
                                "avgProteinG", avgProteinG.toPlainString(),
                                "waterGoalDays", String.valueOf(waterGoalDays),
                                "streakDays", String.valueOf(streakDays)
                        ))
                        .build();

                if (kafkaEventPublisher.publishEmailNotification(event)) {
                    queued++;
                }
            } catch (Exception ex) {
                log.warn("[WEEKLY DIGEST] Failed to prepare digest for '{}': {}", uname, ex.getMessage());
            }
        }
        return queued;
    }

    private long countWaterGoalDays(String username, LocalDate start, LocalDate end) {
        try {
            List<DailyWaterIntake> waterLogs = waterRepository.findByUsernameIgnoreCaseAndLogDateBetweenOrderByLogDateDesc(
                    username, start, end);
            if (waterLogs == null) return 0L;
            return waterLogs.stream()
                    .filter(w -> w.getAmountMl() != null && w.getGoalMl() != null
                            && w.getGoalMl() > 0 && w.getAmountMl() >= w.getGoalMl())
                    .count();
        } catch (Exception ex) {
            return 0L;
        }
    }

    private int computeStreak(String username, LocalDate today) {
        List<LocalDateTime> timestamps = mealLogRepository.findLoggedTimestampsByUsernameSince(
                username, today.minusDays(35).atStartOfDay());
        if (timestamps == null || timestamps.isEmpty()) {
            return 0;
        }
        Set<LocalDate> dates = timestamps.stream()
                .filter(Objects::nonNull)
                .map(LocalDateTime::toLocalDate)
                .collect(Collectors.toSet());
        int streak = 0;
        LocalDate cursor = dates.contains(today) ? today : today.minusDays(1);
        while (dates.contains(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        return streak;
    }
}
