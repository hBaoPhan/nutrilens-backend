package com.nutrilens.meal.event;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.event.MealLoggedEvent;
import com.nutrilens.common.event.WaterUpdatedEvent;
import com.nutrilens.meal.client.AuthServiceClient;
import com.nutrilens.meal.client.NutritionServiceClient;
import com.nutrilens.meal.entity.UserClinicalNotification;
import com.nutrilens.meal.repository.MealLogRepository;
import com.nutrilens.meal.repository.UserClinicalNotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ClinicalNotificationConsumerTest {

    @Mock
    private UserClinicalNotificationRepository notificationRepository;
    @Mock
    private MealLogRepository mealLogRepository;
    @Mock
    private AuthServiceClient authServiceClient;
    @Mock
    private NutritionServiceClient nutritionServiceClient;

    private MealKafkaIdempotencyStore idempotencyStore;
    private ClinicalNotificationConsumer consumer;

    @BeforeEach
    void setUp() {
        idempotencyStore = new MealKafkaIdempotencyStore();
        consumer = new ClinicalNotificationConsumer(
                notificationRepository,
                mealLogRepository,
                authServiceClient,
                nutritionServiceClient,
                idempotencyStore
        );
    }

    @Test
    void onMealLogged_emitsClinicalRiskCalorieExceededAndStreakMilestone() {
        when(authServiceClient.getUserSummary("alice")).thenReturn(UserSummaryDTO.builder()
                .id(5L)
                .username("alice")
                .dailyCalorieGoal(2000)
                .healthConditions("DIABETES")
                .allergies("PEANUT:SEVERE")
                .build());
        when(nutritionServiceClient.getFoodsByCodes(List.of("GOI_CUON"))).thenReturn(List.of(
                FoodItemDTO.builder()
                        .foodCode("GOI_CUON")
                        .displayName("Gỏi cuốn")
                        .allergenTags("PEANUT,SHELLFISH")
                        .conditionRisks("DIABETES")
                        .build()
        ));

        LocalDate anchor = LocalDate.of(2026, 12, 28);
        when(mealLogRepository.findLoggedTimestampsByUsernameSince(eq("alice"), any(LocalDateTime.class)))
                .thenReturn(List.of(
                        anchor.atTime(12, 0),
                        anchor.minusDays(1).atTime(12, 0),
                        anchor.minusDays(2).atTime(12, 0)
                ));

        MealLoggedEvent event = MealLoggedEvent.builder()
                .eventId("clin-evt-1")
                .userId(5L)
                .username("alice")
                .mealLogId(99L)
                .action("CREATED")
                .logDate("2026-12-28")
                .mealKcal(new BigDecimal("950"))
                .mealCarbG(new BigDecimal("92"))
                .todayTotalKcal(new BigDecimal("2400"))
                .foodCodes(List.of("GOI_CUON"))
                .build();

        consumer.onMealLogged(event);

        ArgumentCaptor<UserClinicalNotification> captor = ArgumentCaptor.forClass(UserClinicalNotification.class);
        verify(notificationRepository, times(3)).save(captor.capture());

        List<UserClinicalNotification> saved = captor.getAllValues();
        assertTrue(saved.stream().anyMatch(n ->
                UserClinicalNotification.TYPE_CLINICAL_RISK_ALERT.equals(n.getNotificationType())
                        && UserClinicalNotification.SEVERITY_CRITICAL.equals(n.getSeverity())));
        assertTrue(saved.stream().anyMatch(n ->
                UserClinicalNotification.TYPE_CALORIE_GOAL_EXCEEDED.equals(n.getNotificationType())));
        assertTrue(saved.stream().anyMatch(n ->
                UserClinicalNotification.TYPE_STREAK_MILESTONE.equals(n.getNotificationType())
                        && n.getTitle().contains("3 ngày")));
    }

    @Test
    void onWaterUpdated_createsWaterGoalNotificationOncePerDay() {
        WaterUpdatedEvent first = WaterUpdatedEvent.builder()
                .eventId("water-evt-1")
                .userId(5L)
                .username("alice")
                .logDate("2026-12-28")
                .amountMl(2100)
                .goalMl(2000)
                .deltaMl(300)
                .build();
        WaterUpdatedEvent secondSameDay = WaterUpdatedEvent.builder()
                .eventId("water-evt-2")
                .userId(5L)
                .username("alice")
                .logDate("2026-12-28")
                .amountMl(2350)
                .goalMl(2000)
                .deltaMl(250)
                .build();

        consumer.onWaterUpdated(first);
        consumer.onWaterUpdated(secondSameDay);

        verify(notificationRepository, times(1)).save(argThat(n ->
                UserClinicalNotification.TYPE_WATER_GOAL_ACHIEVED.equals(n.getNotificationType())));
    }
}
