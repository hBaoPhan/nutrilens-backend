package com.nutrilens.recommendation.event;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.event.FoodCatalogChangedEvent;
import com.nutrilens.common.event.MealLoggedEvent;
import com.nutrilens.recommendation.client.AiServiceClient;
import com.nutrilens.recommendation.client.AuthServiceClient;
import com.nutrilens.recommendation.client.MealServiceClient;
import com.nutrilens.recommendation.client.NutritionServiceClient;
import com.nutrilens.recommendation.dto.MealRecommendationResponseDTO;
import com.nutrilens.recommendation.dto.RagRecommendationRequestDTO;
import com.nutrilens.recommendation.dto.RagRecommendationResponseDTO;
import com.nutrilens.recommendation.service.impl.MealRecommendationServiceImpl;
import com.nutrilens.recommendation.store.RecommendationReadModelStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
    @Mock
    private AiServiceClient aiServiceClient;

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
        verify(readModelStore, times(1)).evictUserRecommendationCache("baophan");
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
        verify(readModelStore, times(1)).evictAllRecommendationCaches();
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

    @Test
    void getNextMealRecommendation_filtersAllergensAndEnrichesWithAiRag() {
        ReflectionTestUtils.setField(recommendationService, "aiServiceClient", aiServiceClient);

        UserSummaryDTO user = UserSummaryDTO.builder()
                .username("baophan")
                .dailyCalorieGoal(2000)
                .fitnessGoal("LOSE_WEIGHT")
                .healthConditions("DIABETES")
                .allergies("SEAFOOD")
                .build();
        FoodItemDTO shrimp = FoodItemDTO.builder()
                .foodCode("SHRIMP_BOILED")
                .displayName("Tôm Luộc")
                .kcalPer100g(99.0)
                .proteinPer100g(24.0)
                .build();
        FoodItemDTO chickenSalad = FoodItemDTO.builder()
                .foodCode("CHICKEN_SALAD")
                .displayName("Salad Ức Gà")
                .kcalPer100g(120.0)
                .proteinPer100g(18.0)
                .build();

        when(readModelStore.getUserSummary("baophan")).thenReturn(Optional.of(user));
        when(readModelStore.getTodayCalories(eq("baophan"), any(LocalDate.class)))
                .thenReturn(Optional.of(new BigDecimal("1100")));
        when(readModelStore.getFoodCatalog()).thenReturn(Optional.of(List.of(shrimp, chickenSalad)));
        when(readModelStore.getRecentFoodCodes("baophan")).thenReturn(List.of());

        RagRecommendationResponseDTO ragResp = RagRecommendationResponseDTO.builder()
                .status("SUCCESS")
                .modelSource("AI_RAG_GEMINI")
                .aiReasoningSummary("Salad Ức Gà ít tinh bột, giàu đạm và an toàn không hải sản cho mục tiêu của bạn.")
                .recommendedDishes(List.of(
                        RagRecommendationResponseDTO.RecommendedDishDTO.builder()
                                .foodCode("CHICKEN_SALAD")
                                .displayName("Salad Ức Gà")
                                .build()
                ))
                .build();
        when(aiServiceClient.suggestNextMeal(any(RagRecommendationRequestDTO.class)))
                .thenReturn(Optional.of(ragResp));

        MealRecommendationResponseDTO result = recommendationService.getNextMealRecommendation("baophan");

        ArgumentCaptor<RagRecommendationRequestDTO> captor = ArgumentCaptor.forClass(RagRecommendationRequestDTO.class);
        verify(aiServiceClient, times(1)).suggestNextMeal(captor.capture());

        RagRecommendationRequestDTO sentReq = captor.getValue();
        assertEquals(List.of("DIABETES"), sentReq.getUserContext().getHealthConditions());
        assertEquals(List.of("SEAFOOD"), sentReq.getUserContext().getAllergies());
        assertEquals(1, sentReq.getCandidateFoods().size());
        assertEquals("CHICKEN_SALAD", sentReq.getCandidateFoods().get(0).getFoodCode());

        assertEquals("CHICKEN_SALAD", result.getFoodCode());
        assertEquals("AI_RAG_GEMINI", result.getModelSource());
        assertTrue(result.getAiAdvice().contains("an toàn không hải sản"));
        verify(readModelStore, times(1)).saveCachedNextMealRecommendation(eq("baophan"), anyString(), eq(result));
    }

    @Test
    void getNextMealRecommendation_fallsBackToJavaRulesWhenAiServiceUnavailable() {
        ReflectionTestUtils.setField(recommendationService, "aiServiceClient", aiServiceClient);

        UserSummaryDTO user = UserSummaryDTO.builder()
                .username("baophan")
                .dailyCalorieGoal(2000)
                .fitnessGoal("MAINTAIN")
                .build();
        FoodItemDTO pho = FoodItemDTO.builder()
                .foodCode("PHO_BO")
                .displayName("Phở Bò")
                .kcalPer100g(90.0)
                .proteinPer100g(8.0)
                .build();

        when(readModelStore.getUserSummary("baophan")).thenReturn(Optional.of(user));
        when(readModelStore.getTodayCalories(eq("baophan"), any(LocalDate.class)))
                .thenReturn(Optional.of(new BigDecimal("1000")));
        when(readModelStore.getFoodCatalog()).thenReturn(Optional.of(List.of(pho)));
        when(readModelStore.getRecentFoodCodes("baophan")).thenReturn(List.of());
        when(aiServiceClient.suggestNextMeal(any(RagRecommendationRequestDTO.class)))
                .thenReturn(Optional.empty());

        MealRecommendationResponseDTO result = recommendationService.getNextMealRecommendation("baophan");

        assertEquals("PHO_BO", result.getFoodCode());
        assertEquals("JAVA_RULE_FALLBACK", result.getModelSource());
        assertNotNull(result.getAiAdvice());
        assertFalse(result.getAiAdvice().isBlank());
    }
}
