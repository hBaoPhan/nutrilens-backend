package com.nutrilens.recommendation.event;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.event.FoodCatalogChangedEvent;
import com.nutrilens.common.event.MealLoggedEvent;
import com.nutrilens.recommendation.client.AuthServiceClient;
import com.nutrilens.recommendation.client.MealServiceClient;
import com.nutrilens.recommendation.client.NutritionServiceClient;
import com.nutrilens.recommendation.dto.MealRecommendationResponseDTO;
import com.nutrilens.recommendation.service.impl.MealRecommendationServiceImpl;
import com.nutrilens.recommendation.store.RecommendationReadModelStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RecommendationKafkaReadModelTest {

    @Mock
    private RecommendationReadModelStore readModelStore;
    @Mock
    private AuthServiceClient authServiceClient;
    @Mock
    private MealServiceClient mealServiceClient;
    @Mock
    private NutritionServiceClient nutritionServiceClient;

    private RecommendationEventConsumer consumer;
    private MealRecommendationServiceImpl recommendationService;

    @BeforeEach
    void setUp() {
        consumer = new RecommendationEventConsumer(readModelStore);
        recommendationService = new MealRecommendationServiceImpl(
                authServiceClient,
                mealServiceClient,
                nutritionServiceClient
        );
        ReflectionTestUtils.setField(recommendationService, "readModelStore", readModelStore);
    }

    @Test
    void handleMealLogged_updatesReadModelAndSkipsDuplicateEvent() {
        MealLoggedEvent event = MealLoggedEvent.builder()
                .eventId("evt-meal-001")
                .username("baophan")
                .action("CREATED")
                .logDate("2026-11-29")
                .todayTotalKcal(new BigDecimal("1150.00"))
                .foodCodes(List.of("PHO_BO"))
                .build();

        when(readModelStore.markEventProcessedIfNew("evt-meal-001")).thenReturn(true, false);

        consumer.handleMealLogged(event);
        consumer.handleMealLogged(event); // duplicate delivery

        verify(readModelStore, times(1)).saveTodayCalories("baophan", "2026-11-29", new BigDecimal("1150.00"));
        verify(readModelStore, times(1)).recordRecentFoodCodes("baophan", List.of("PHO_BO"));
    }

    @Test
    void handleFoodCatalogChanged_evictsCatalogCache() {
        FoodCatalogChangedEvent event = FoodCatalogChangedEvent.builder()
                .eventId("evt-cat-001")
                .foodCode("BUN_CHA")
                .action("UPDATED")
                .build();
        when(readModelStore.markEventProcessedIfNew("evt-cat-001")).thenReturn(true);

        consumer.handleFoodCatalogChanged(event);

        verify(readModelStore, times(1)).evictFoodCatalog();
    }

    @Test
    void getNextMealRecommendation_readsFromCqrsStoreAndAvoidsRecentFood() {
        UserSummaryDTO user = UserSummaryDTO.builder()
                .username("baophan")
                .dailyCalorieGoal(2000)
                .fitnessGoal("LOSE_WEIGHT")
                .build();
        FoodItemDTO pho = FoodItemDTO.builder()
                .foodCode("PHO_BO")
                .displayName("Phở Bò")
                .kcalPer100g(90.0)
                .proteinPer100g(8.0)
                .build();
        FoodItemDTO salad = FoodItemDTO.builder()
                .foodCode("SALAD_GA")
                .displayName("Salad Ức Gà")
                .kcalPer100g(110.0)
                .proteinPer100g(15.0)
                .build();

        when(readModelStore.getUserSummary("baophan")).thenReturn(Optional.of(user));
        when(readModelStore.getTodayCalories(eq("baophan"), any(LocalDate.class)))
                .thenReturn(Optional.of(new BigDecimal("1200")));
        when(readModelStore.getFoodCatalog()).thenReturn(Optional.of(List.of(pho, salad)));
        when(readModelStore.getRecentFoodCodes("baophan")).thenReturn(List.of("PHO_BO"));

        MealRecommendationResponseDTO result = recommendationService.getNextMealRecommendation("baophan");

        // Must pick SALAD_GA even though PHO_BO has lower kcal, because PHO_BO was recently logged
        assertEquals("SALAD_GA", result.getFoodCode());
        assertEquals(new BigDecimal("800"), result.getRemainingTodayKcal());

        // Zero Feign calls when CQRS Read Model hits!
        verifyNoInteractions(authServiceClient, mealServiceClient, nutritionServiceClient);
    }
}
