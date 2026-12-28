package com.nutrilens.meal.event;

import com.nutrilens.common.event.MealLoggedEvent;
import com.nutrilens.meal.service.DailyAnalyticsProjectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DailyAnalyticsProjectionConsumerTest {

    @Mock
    private DailyAnalyticsProjectionService projectionService;

    private MealKafkaIdempotencyStore idempotencyStore;
    private DailyAnalyticsProjectionConsumer consumer;

    @BeforeEach
    void setUp() {
        idempotencyStore = new MealKafkaIdempotencyStore();
        consumer = new DailyAnalyticsProjectionConsumer(projectionService, idempotencyStore);
    }

    @Test
    void onMealLogged_refreshesTargetDayOnceAndDeduplicatesRedelivery() {
        MealLoggedEvent event = MealLoggedEvent.builder()
                .eventId("meal-evt-1")
                .username("alice")
                .action("CREATED")
                .logDate("2026-12-28")
                .build();

        consumer.onMealLogged(event);
        consumer.onMealLogged(event);

        verify(projectionService, times(1)).refreshSingleDay(LocalDate.of(2026, 12, 28));
    }

    @Test
    void onMealLogged_handlesUpdatedAndDeletedActionsOnSameDate() {
        MealLoggedEvent updated = MealLoggedEvent.builder()
                .eventId("meal-evt-2")
                .username("alice")
                .action("UPDATED")
                .logDate("2026-12-27")
                .build();
        MealLoggedEvent deleted = MealLoggedEvent.builder()
                .eventId("meal-evt-3")
                .username("alice")
                .action("DELETED")
                .logDate("2026-12-27")
                .build();

        consumer.onMealLogged(updated);
        consumer.onMealLogged(deleted);

        verify(projectionService, times(2)).refreshSingleDay(LocalDate.of(2026, 12, 27));
    }
}
