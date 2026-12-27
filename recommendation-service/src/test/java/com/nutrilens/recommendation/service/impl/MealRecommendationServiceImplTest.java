package com.nutrilens.recommendation.service.impl;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.recommendation.client.AiServiceClient;
import com.nutrilens.recommendation.client.AuthServiceClient;
import com.nutrilens.recommendation.client.MealServiceClient;
import com.nutrilens.recommendation.client.NutritionServiceClient;
import com.nutrilens.recommendation.dto.MealRecommendationResponseDTO;
import com.nutrilens.recommendation.dto.RagRecommendationRequestDTO;
import com.nutrilens.recommendation.dto.RagRecommendationResponseDTO;
import com.nutrilens.recommendation.store.RecommendationReadModelStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MealRecommendationServiceImplTest {

    @Mock
    private AuthServiceClient authServiceClient;

    @Mock
    private MealServiceClient mealServiceClient;

    @Mock
    private NutritionServiceClient nutritionServiceClient;

    @Mock
    private AiServiceClient aiServiceClient;

    @Mock
    private RecommendationReadModelStore readModelStore;

    @InjectMocks
    private MealRecommendationServiceImpl service;

    @Test
    void filtersByDbAllergenTagsAndForwardsConditionRisksAndMacrosToRag() {
        ReflectionTestUtils.setField(service, "aiServiceClient", aiServiceClient);
        ReflectionTestUtils.setField(service, "readModelStore", readModelStore);

        UserSummaryDTO user = UserSummaryDTO.builder()
                .id(7L)
                .username("eatclean_user")
                .dailyCalorieGoal(1900)
                .fitnessGoal("LOSE_WEIGHT")
                .weightKg(62.0)
                .heightCm(168.0)
                .allergies("SEAFOOD,PEANUT")
                .healthConditions("HYPERTENSION,GOUT")
                .build();

        FoodItemDTO bunRieu = FoodItemDTO.builder()
                .foodCode("BUN_RIEU")
                .displayName("Bún Riêu Cua Đậu Hũ Cà Chua")
                .category("Lunch")
                .foodType("COMPOSITE_DISH")
                .allergenTags("SEAFOOD,SOY")
                .conditionRisks("GOUT,HYPERTENSION")
                .kcalPer100g(112.0)
                .proteinPer100g(6.9)
                .servingWeightG(450.0)
                .build();

        FoodItemDTO flywheelDish = FoodItemDTO.builder()
                .foodCode("FLYWHEEL_SATAY_BOWL")
                .displayName("Cơm Sốt Satay Đặc Biệt")
                .category("Lunch")
                .foodType("COMPOSITE_DISH")
                .allergenTags("PEANUT")
                .kcalPer100g(165.0)
                .proteinPer100g(11.0)
                .servingWeightG(320.0)
                .build();

        FoodItemDTO avocado = FoodItemDTO.builder()
                .foodCode("AVOCADO")
                .displayName("Bơ Sáp Tươi Eat Clean")
                .category("Breakfast")
                .foodType("ATOMIC_INGREDIENT")
                .allergenTags(null)
                .conditionRisks("DYSLIPIDEMIA")
                .kcalPer100g(160.0)
                .proteinPer100g(2.0)
                .servingWeightG(100.0)
                .build();

        when(readModelStore.getUserSummary("eatclean_user")).thenReturn(Optional.of(user));
        when(readModelStore.getTodayCalories(anyString(), any())).thenReturn(Optional.of(BigDecimal.valueOf(700)));
        when(readModelStore.getTodayMacros(anyString(), any())).thenReturn(Optional.of(
                new RecommendationReadModelStore.TodayMacros(BigDecimal.valueOf(25), BigDecimal.valueOf(90), BigDecimal.valueOf(18))));
        when(readModelStore.getRecentFoodCodes("eatclean_user")).thenReturn(List.of("CUSTOM_TRA_SUA"));
        when(readModelStore.getRecentMealNames("eatclean_user")).thenReturn(List.of("Trà Sữa Trân Châu"));
        when(readModelStore.getCachedNextMealRecommendation(anyString(), anyString())).thenReturn(Optional.empty());
        when(readModelStore.getFoodCatalog()).thenReturn(Optional.of(List.of(bunRieu, flywheelDish, avocado)));
        when(aiServiceClient.suggestNextMeal(any())).thenReturn(Optional.empty());

        MealRecommendationResponseDTO resp = service.getNextMealRecommendation("eatclean_user");

        assertThat(resp.getFoodCode()).isEqualTo("AVOCADO");
        assertThat(resp.getRecommendationType()).isEqualTo("SINGLE_DISH");
        ArgumentCaptor<RagRecommendationRequestDTO> captor = ArgumentCaptor.forClass(RagRecommendationRequestDTO.class);
        verify(aiServiceClient).suggestNextMeal(captor.capture());

        RagRecommendationRequestDTO sentReq = captor.getValue();
        assertThat(sentReq.getUserContext().getTodayConsumedProteinG()).isEqualTo(25.0);
        assertThat(sentReq.getUserContext().getRecentMealNames()).containsExactly("Trà Sữa Trân Châu");
        assertThat(sentReq.getUserContext().getHealthConditions()).containsExactlyInAnyOrder("HYPERTENSION", "GOUT");

        List<RagRecommendationRequestDTO.CandidateFoodDTO> sent = sentReq.getCandidateFoods();
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).getFoodCode()).isEqualTo("AVOCADO");
        assertThat(sent.get(0).getFoodType()).isEqualTo("ATOMIC_INGREDIENT");
        assertThat(sent.get(0).getConditionRisks()).containsExactly("DYSLIPIDEMIA");

        // Verify cache signature includes sorted health conditions
        ArgumentCaptor<String> sigCaptor = ArgumentCaptor.forClass(String.class);
        verify(readModelStore).getCachedNextMealRecommendation(anyString(), sigCaptor.capture());
        assertThat(sigCaptor.getValue()).contains("GOUT-HYPERTENSION");
    }

    @Test
    void neverFallsBackToAllergenicDishesWhenAllCatalogItemsMatchAllergy() {
        ReflectionTestUtils.setField(service, "aiServiceClient", aiServiceClient);

        UserSummaryDTO user = UserSummaryDTO.builder()
                .id(8L)
                .username("strict_allergy_user")
                .dailyCalorieGoal(2000)
                .fitnessGoal("MAINTAIN")
                .allergies("SEAFOOD,EGG")
                .build();

        FoodItemDTO shrimp = FoodItemDTO.builder()
                .foodCode("SHRIMP_BOILED")
                .displayName("Tôm Luộc")
                .allergenTags("SEAFOOD")
                .kcalPer100g(99.0)
                .build();
        FoodItemDTO egg = FoodItemDTO.builder()
                .foodCode("BOILED_EGG")
                .displayName("Trứng Gà Luộc")
                .allergenTags("EGG")
                .kcalPer100g(155.0)
                .build();

        when(authServiceClient.getUserSummary("strict_allergy_user")).thenReturn(user);
        when(mealServiceClient.getTodayCalories("strict_allergy_user")).thenReturn(BigDecimal.valueOf(500));
        when(nutritionServiceClient.getFoods(null)).thenReturn(List.of(shrimp, egg));

        MealRecommendationResponseDTO resp = service.getNextMealRecommendation("strict_allergy_user");

        assertThat(resp.getRecommendationType()).isEqualTo("NO_SAFE_MATCH");
        assertThat(resp.getFoodCode()).isEmpty();
        assertThat(resp.getRecommendedDish()).isEmpty();
        assertThat(resp.getRecommendedDishes()).isEmpty();
        assertThat(resp.getCandidateDishes()).isEmpty();
        assertThat(resp.getModelSource()).isEqualTo("CLINICAL_ALLERGY_GUARD");
        assertThat(resp.getClinicalWarnings()).isNotEmpty();
        verify(aiServiceClient, never()).suggestNextMeal(any());
    }

    @Test
    void mapsEatCleanComboResponseFromAiServiceWithComponentIcons() {
        ReflectionTestUtils.setField(service, "aiServiceClient", aiServiceClient);

        UserSummaryDTO user = UserSummaryDTO.builder()
                .id(9L)
                .username("combo_user")
                .dailyCalorieGoal(1800)
                .fitnessGoal("LOSE_WEIGHT")
                .weightKg(60.0)
                .build();

        FoodItemDTO chicken = FoodItemDTO.builder()
                .foodCode("CHICKEN_BREAST")
                .displayName("Ức Gà Luộc")
                .foodType("ATOMIC_INGREDIENT")
                .kcalPer100g(165.0)
                .proteinPer100g(31.0)
                .emoji("🍗")
                .iconType("chicken")
                .iconBgColor("#FEF3C7")
                .iconColor("#D97706")
                .build();
        FoodItemDTO sweetPotato = FoodItemDTO.builder()
                .foodCode("SWEET_POTATO")
                .displayName("Khoai Lang Luộc")
                .foodType("ATOMIC_INGREDIENT")
                .kcalPer100g(86.0)
                .proteinPer100g(1.6)
                .emoji("🍠")
                .build();

        RagRecommendationResponseDTO aiResp = RagRecommendationResponseDTO.builder()
                .status("SUCCESS")
                .modelSource("GEMINI_RAG_V2")
                .recommendationType("EAT_CLEAN_COMBO")
                .aiReasoningSummary("Combo Eat Clean giàu đạm giúp no lâu khi giảm cân.")
                .recommendedDishes(List.of(
                        RagRecommendationResponseDTO.RecommendedDishDTO.builder()
                                .foodCode("COMBO_EAT_CLEAN_BALANCED")
                                .displayName("Combo Eat Clean: Ức Gà Luộc + Khoai Lang Luộc")
                                .category("Eat Clean")
                                .suggestedWeightG(300.0)
                                .estimatedKcal(376.5)
                                .proteinG(48.9)
                                .carbG(30.0)
                                .fatG(5.4)
                                .build()
                ))
                .comboItems(List.of(
                        RagRecommendationResponseDTO.RecommendedDishDTO.builder()
                                .foodCode("CHICKEN_BREAST")
                                .displayName("Ức Gà Luộc")
                                .suggestedWeightG(150.0)
                                .estimatedKcal(247.5)
                                .proteinG(46.5)
                                .build(),
                        RagRecommendationResponseDTO.RecommendedDishDTO.builder()
                                .foodCode("SWEET_POTATO")
                                .displayName("Khoai Lang Luộc")
                                .suggestedWeightG(150.0)
                                .estimatedKcal(129.0)
                                .proteinG(2.4)
                                .build()
                ))
                .build();

        when(authServiceClient.getUserSummary("combo_user")).thenReturn(user);
        when(mealServiceClient.getTodayCalories("combo_user")).thenReturn(BigDecimal.valueOf(600));
        when(nutritionServiceClient.getFoods(null)).thenReturn(List.of(chicken, sweetPotato));
        when(aiServiceClient.suggestNextMeal(any())).thenReturn(Optional.of(aiResp));

        MealRecommendationResponseDTO resp = service.getNextMealRecommendation("combo_user");

        assertThat(resp.getRecommendationType()).isEqualTo("EAT_CLEAN_COMBO");
        assertThat(resp.getFoodCode()).isEqualTo("COMBO_EAT_CLEAN_BALANCED");
        assertThat(resp.getRecommendedDishes()).hasSize(1);
        assertThat(resp.getComboItems()).hasSize(2);
        assertThat(resp.getComboItems().get(0).getIconType()).isEqualTo("chicken");
        assertThat(resp.getComboItems().get(1).getEmoji()).isEqualTo("🍠");
    }
}
