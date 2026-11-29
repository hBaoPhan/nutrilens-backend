package com.nutrilens.meal.service.impl;

import com.nutrilens.common.event.WaterUpdatedEvent;
import com.nutrilens.common.exception.BadRequestException;
import com.nutrilens.meal.dto.AddWaterIntakeRequestDTO;
import com.nutrilens.meal.dto.WaterIntakeResponseDTO;
import com.nutrilens.meal.entity.DailyWaterIntake;
import com.nutrilens.meal.repository.DailyWaterIntakeRepository;
import com.nutrilens.meal.service.WaterIntakeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class WaterIntakeServiceImpl implements WaterIntakeService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int DEFAULT_GOAL_ML = 2300;

    private final DailyWaterIntakeRepository waterIntakeRepository;

    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional(readOnly = true)
    public WaterIntakeResponseDTO getTodayWaterIntake(String username, Integer fallbackGoalMl) {
        String cleanUser = username.trim();
        LocalDate today = LocalDate.now(VN_ZONE);
        int defaultGoal = sanitizeGoal(fallbackGoalMl);

        return waterIntakeRepository.findByUsernameIgnoreCaseAndLogDate(cleanUser, today)
                .map(this::mapToDTO)
                .orElseGet(() -> WaterIntakeResponseDTO.builder()
                        .username(cleanUser)
                        .logDate(today)
                        .amountMl(0)
                        .goalMl(defaultGoal)
                        .percentage(0)
                        .build());
    }

    @Override
    @Transactional(readOnly = true)
    public List<WaterIntakeResponseDTO> getWaterIntakeHistory(String username, int days) {
        String cleanUser = username.trim();
        int safeDays = Math.min(90, Math.max(1, days));
        LocalDate end = LocalDate.now(VN_ZONE);
        LocalDate start = end.minusDays(safeDays - 1L);

        return waterIntakeRepository
                .findByUsernameIgnoreCaseAndLogDateBetweenOrderByLogDateDesc(cleanUser, start, end)
                .stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public WaterIntakeResponseDTO addWaterIntake(Long userId, String username, AddWaterIntakeRequestDTO request) {
        String cleanUser = username.trim();
        long safeUserId = userId != null ? userId : 0L;
        LocalDate targetDate = parseDateOrToday(request.getLogDate());
        int updateGoalFlag = request.getGoalMl() != null ? 1 : 0;
        int effectiveGoal = sanitizeGoal(request.getGoalMl());

        log.info("[WATER SERVICE] Atomic delta {} ml for user '{}' on {}", request.getDeltaMl(), cleanUser, targetDate);

        waterIntakeRepository.upsertAtomicDelta(
                safeUserId,
                cleanUser,
                targetDate,
                request.getDeltaMl(),
                effectiveGoal,
                updateGoalFlag
        );

        DailyWaterIntake updated = waterIntakeRepository.findByUsernameIgnoreCaseAndLogDate(cleanUser, targetDate)
                .orElseThrow(() -> new IllegalStateException("Failed to load daily water intake after upsert"));
        publishWaterUpdatedEvent(updated, request.getDeltaMl());
        return mapToDTO(updated);
    }

    @Override
    @Transactional
    public WaterIntakeResponseDTO resetTodayWaterIntake(Long userId, String username, Integer fallbackGoalMl) {
        String cleanUser = username.trim();
        long safeUserId = userId != null ? userId : 0L;
        LocalDate today = LocalDate.now(VN_ZONE);
        int defaultGoal = sanitizeGoal(fallbackGoalMl);

        log.info("[WATER SERVICE] Resetting daily water intake for user '{}' on {}", cleanUser, today);

        waterIntakeRepository.resetAtomic(safeUserId, cleanUser, today, defaultGoal);

        DailyWaterIntake updated = waterIntakeRepository.findByUsernameIgnoreCaseAndLogDate(cleanUser, today)
                .orElseThrow(() -> new IllegalStateException("Failed to load daily water intake after reset"));
        publishWaterUpdatedEvent(updated, 0);
        return mapToDTO(updated);
    }

    private void publishWaterUpdatedEvent(DailyWaterIntake entity, Integer deltaMl) {
        if (eventPublisher == null || entity == null || entity.getUsername() == null) {
            return;
        }
        eventPublisher.publishEvent(WaterUpdatedEvent.builder()
                .username(entity.getUsername())
                .userId(entity.getUserId())
                .logDate(entity.getLogDate() != null ? entity.getLogDate().toString() : LocalDate.now(VN_ZONE).toString())
                .amountMl(entity.getAmountMl() != null ? entity.getAmountMl() : 0)
                .goalMl(entity.getGoalMl() != null ? entity.getGoalMl() : DEFAULT_GOAL_ML)
                .deltaMl(deltaMl != null ? deltaMl : 0)
                .build());
    }

    private LocalDate parseDateOrToday(String rawDate) {
        if (rawDate == null || rawDate.isBlank()) {
            return LocalDate.now(VN_ZONE);
        }
        try {
            return LocalDate.parse(rawDate.trim());
        } catch (DateTimeParseException ex) {
            throw new BadRequestException("Invalid logDate format, expected YYYY-MM-DD");
        }
    }

    private int sanitizeGoal(Integer goalMl) {
        if (goalMl == null) {
            return DEFAULT_GOAL_ML;
        }
        return Math.min(10000, Math.max(500, goalMl));
    }

    private WaterIntakeResponseDTO mapToDTO(DailyWaterIntake entity) {
        int amount = entity.getAmountMl() != null ? entity.getAmountMl() : 0;
        int goal = (entity.getGoalMl() != null && entity.getGoalMl() > 0) ? entity.getGoalMl() : DEFAULT_GOAL_ML;
        int pct = (int) Math.round(Math.min(100.0, (amount * 100.0) / goal));

        return WaterIntakeResponseDTO.builder()
                .id(entity.getId())
                .userId(entity.getUserId())
                .username(entity.getUsername())
                .logDate(entity.getLogDate())
                .amountMl(amount)
                .goalMl(goal)
                .percentage(pct)
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
