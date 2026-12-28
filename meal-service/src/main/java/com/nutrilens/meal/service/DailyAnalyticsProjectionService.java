package com.nutrilens.meal.service;

import com.nutrilens.meal.entity.DailyMealAnalyticsProjection;
import com.nutrilens.meal.entity.MealLog;
import com.nutrilens.meal.repository.DailyMealAnalyticsProjectionRepository;
import com.nutrilens.meal.repository.MealLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Maintains the CQRS read-model table {@code daily_meal_analytics_projection}.
 * Recomputes exact per-day totals on each Kafka {@code MEAL_LOGGED} event so CREATED/UPDATED/DELETED
 * mutations never drift, and performs an automatic background backfill on startup when empty.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DailyAnalyticsProjectionService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final DailyMealAnalyticsProjectionRepository projectionRepository;
    private final MealLogRepository mealLogRepository;

    @EventListener(ApplicationReadyEvent.class)
    public void bootstrapIfEmpty() {
        Thread.ofVirtual().name("meal-analytics-backfill").start(() -> {
            try {
                if (projectionRepository.count() == 0 && mealLogRepository.count() > 0) {
                    int days = rebuildProjections(90);
                    log.info("[ANALYTICS PROJECTION] Bootstrapped {} daily projection records from historical meals", days);
                }
            } catch (Exception ex) {
                log.warn("[ANALYTICS PROJECTION] Startup backfill skipped: {}", ex.getMessage());
            }
        });
    }

    @Transactional
    public DailyMealAnalyticsProjection refreshSingleDay(LocalDate statDate) {
        if (statDate == null) {
            return null;
        }
        LocalDateTime dayStart = statDate.atStartOfDay();
        LocalDateTime dayEnd = statDate.plusDays(1).atStartOfDay();
        List<MealLog> dayLogs = mealLogRepository.findByLoggedAtGreaterThanEqualAndLoggedAtLessThan(dayStart, dayEnd);
        DailyMealAnalyticsProjection projection = aggregateDay(statDate, dayLogs);
        return projectionRepository.save(projection);
    }

    @Transactional
    public int rebuildProjections(int days) {
        int safeDays = Math.min(365, Math.max(1, days));
        LocalDate today = LocalDate.now(VN_ZONE);
        LocalDate startDate = today.minusDays(safeDays - 1L);
        List<MealLog> logs = mealLogRepository.findByLoggedAtGreaterThanEqual(startDate.atStartOfDay());

        Map<LocalDate, List<MealLog>> grouped = new HashMap<>();
        if (logs != null) {
            for (MealLog m : logs) {
                if (m.getLoggedAt() != null) {
                    grouped.computeIfAbsent(m.getLoggedAt().toLocalDate(), k -> new ArrayList<>()).add(m);
                }
            }
        }

        List<DailyMealAnalyticsProjection> batch = new ArrayList<>();
        for (int i = 0; i < safeDays; i++) {
            LocalDate date = startDate.plusDays(i);
            List<MealLog> dayLogs = grouped.getOrDefault(date, List.of());
            batch.add(aggregateDay(date, dayLogs));
        }
        projectionRepository.saveAll(batch);
        log.info("[ANALYTICS PROJECTION] Rebuilt {} daily projection rows ({}..{})", batch.size(), startDate, today);
        return batch.size();
    }

    @Transactional(readOnly = true)
    public List<DailyMealAnalyticsProjection> getProjections(LocalDate startDate, LocalDate endDate) {
        return projectionRepository.findByStatDateBetweenOrderByStatDateAsc(startDate, endDate);
    }

    private DailyMealAnalyticsProjection aggregateDay(LocalDate statDate, List<MealLog> dayLogs) {
        long scans = 0L;
        BigDecimal totalKcal = BigDecimal.ZERO;
        BigDecimal totalP = BigDecimal.ZERO;
        BigDecimal totalC = BigDecimal.ZERO;
        BigDecimal totalF = BigDecimal.ZERO;
        long breakfast = 0L;
        long lunch = 0L;
        long dinner = 0L;
        long snack = 0L;

        if (dayLogs != null) {
            for (MealLog m : dayLogs) {
                scans++;
                if (m.getTotalKcal() != null) totalKcal = totalKcal.add(m.getTotalKcal());
                if (m.getTotalProteinG() != null) totalP = totalP.add(m.getTotalProteinG());
                if (m.getTotalCarbG() != null) totalC = totalC.add(m.getTotalCarbG());
                if (m.getTotalFatG() != null) totalF = totalF.add(m.getTotalFatG());

                String type = m.getMealType() != null ? m.getMealType().trim().toUpperCase() : "";
                switch (type) {
                    case "BREAKFAST" -> breakfast++;
                    case "LUNCH" -> lunch++;
                    case "DINNER" -> dinner++;
                    default -> snack++;
                }
            }
        }

        return DailyMealAnalyticsProjection.builder()
                .statDate(statDate)
                .mealScans(scans)
                .totalKcal(totalKcal.setScale(2, RoundingMode.HALF_UP))
                .totalProteinG(totalP.setScale(2, RoundingMode.HALF_UP))
                .totalCarbG(totalC.setScale(2, RoundingMode.HALF_UP))
                .totalFatG(totalF.setScale(2, RoundingMode.HALF_UP))
                .breakfastCount(breakfast)
                .lunchCount(lunch)
                .dinnerCount(dinner)
                .snackCount(snack)
                .updatedAt(LocalDateTime.now())
                .build();
    }
}
