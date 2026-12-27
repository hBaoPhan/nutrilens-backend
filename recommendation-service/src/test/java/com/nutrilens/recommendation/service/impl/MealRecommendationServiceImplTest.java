package com.nutrilens.recommendation.service.impl;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.recommendation.client.AiServiceClient;
import com.nutrilens.recommendation.client.AuthServiceClient;
import com.nutrilens.recommendation.client.MealServiceClient;
import com.nutrilens.recommendation.client.NutritionServiceClient;
import com.nutrilens.recommendation.dto.MealRecommendationResponseDTO;
import com.nutrilens.recommendation.dto.RagRecommendationRequestDTO;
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

    @InjectMocks
    private MealRecommendationServiceImpl service;

    @Test
    void filtersByDbAllergenTagsAndForwardsAtomicFoodTypeToRag() {
        ReflectionTestUtils.setField(service, "aiServiceClient", aiServiceClient);

        UserSummaryDTO user = UserSummaryDTO.builder()
                .id(7L)
                .username("eatclean_user")
                .dailyCalorieGoal(1900)
                .fitnessGoal("LOSE_WEIGHT")
                .weightKg(62.0)
                .heightCm(168.0)
                .allergies("SEAFOOD,PEANUT")
                .healthConditions("HYPERTENSION")
                .build();

        // Dish 1: New VietFood67 dish with DB allergen_tags = SEAFOOD (must be excluded)
        FoodItemDTO bunRieu = FoodItemDTO.builder()
                .foodCode("BUN_RIEU")
                .displayName("Bún Riêu Cua Đậu Hũ Cà Chua")
                .category("Lunch")
                .foodType("COMPOSITE_DISH")
                .allergenTags("SEAFOOD,SOY")
                .kcalPer100g(112.0)
                .proteinPer100g(6.9)
                .servingWeightG(450.0)
                .build();

        // Dish 2: Arbitrary future Admin Discovery Flywheel dish with DB allergen_tags = PEANUT (must be excluded even without keyword match)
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

        // Dish 3: New Eat Clean atomic dish (safe -> must survive and retain ATOMIC_INGREDIENT foodType)
        FoodItemDTO avocado = FoodItemDTO.builder()
                .foodCode("AVOCADO")
                .displayName("Bơ Sáp Tươi Eat Clean")
                .category("Breakfast")
                .foodType("ATOMIC_INGREDIENT")
                .allergenTags(null)
                .kcalPer100g(160.0)
                .proteinPer100g(2.0)
                .servingWeightG(100.0)
                .build();

        when(authServiceClient.getUserSummary("eatclean_user")).thenReturn(user);
        when(mealServiceClient.getTodayCalories("eatclean_user")).thenReturn(BigDecimal.valueOf(700));
        when(nutritionServiceClient.getFoods(null)).thenReturn(List.of(bunRieu, flywheelDish, avocado));
        when(aiServiceClient.suggestNextMeal(any())).thenReturn(Optional.empty());

        MealRecommendationResponseDTO resp = service.getNextMealRecommendation("eatclean_user");

        assertThat(resp.getFoodCode()).isEqualTo("AVOCADO");
        ArgumentCaptor<RagRecommendationRequestDTO> captor = ArgumentCaptor.forClass(RagRecommendationRequestDTO.class);
        verify(aiServiceClient).suggestNextMeal(captor.capture());
        List<RagRecommendationRequestDTO.CandidateFoodDTO> sent = captor.getValue().getCandidateFoods();
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).getFoodCode()).isEqualTo("AVOCADO");
        assertThat(sent.get(0).getFoodType()).isEqualTo("ATOMIC_INGREDIENT");
    }
}
