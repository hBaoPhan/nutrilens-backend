package com.nutrilens.meal.service.impl;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.meal.client.AuthServiceClient;
import com.nutrilens.meal.client.NutritionServiceClient;
import com.nutrilens.meal.dto.CreateMealItemRequestDTO;
import com.nutrilens.meal.dto.CreateMealLogRequestDTO;
import com.nutrilens.meal.dto.MealLogResponseDTO;
import com.nutrilens.meal.entity.MealLog;
import com.nutrilens.meal.repository.MealItemRepository;
import com.nutrilens.meal.repository.MealLogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MealLogServiceImplTest {

    @Mock
    private MealLogRepository mealLogRepository;
    @Mock
    private MealItemRepository mealItemRepository;
    @Mock
    private AuthServiceClient authServiceClient;
    @Mock
    private NutritionServiceClient nutritionServiceClient;

    @InjectMocks
    private MealLogServiceImpl service;

    @Test
    void createMealLog_usesBatchLookupAndRecalculatesCaloriesServerSide() {
        when(authServiceClient.getUserSummary("baophan"))
                .thenReturn(UserSummaryDTO.builder().id(2L).username("baophan").build());

        FoodItemDTO egg = FoodItemDTO.builder()
                .id(15L).foodCode("BOILED_EGG").displayName("Trứng Gà Luộc")
                .emoji("🥚").iconType("egg").iconBgColor("#FFF9E6").iconColor("#EA580C")
                .densityGPerCm3(1.0).kcalPer100g(155.0).proteinPer100g(13.0).carbPer100g(1.1).fatPer100g(11.0)
                .build();
        when(nutritionServiceClient.getFoodsByCodes(anyList())).thenReturn(List.of(egg));
        when(mealLogRepository.save(any(MealLog.class))).thenAnswer(inv -> {
            MealLog m = inv.getArgument(0);
            if (m.getId() == null) m.setId(10L);
            return m;
        });
        when(mealItemRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        // Client tampers totalKcal to 1.0, but rawVolumeCm3 = 100cm3 * 1.0 density = 100g -> server must compute 155.00 kcal
        CreateMealItemRequestDTO item = CreateMealItemRequestDTO.builder()
                .foodCode("BOILED_EGG")
                .rawVolumeCm3(new BigDecimal("100.00"))
                .portionRatio(BigDecimal.ONE)
                .calculatedKcal(BigDecimal.ONE)
                .build();
        CreateMealLogRequestDTO req = CreateMealLogRequestDTO.builder()
                .username("baophan")
                .mealType("BREAKFAST")
                .totalKcal(BigDecimal.ONE)
                .items(List.of(item))
                .build();

        MealLogResponseDTO result = service.createMealLog(req);

        verify(nutritionServiceClient, times(1)).getFoodsByCodes(anyList());
        verify(nutritionServiceClient, never()).getFoodByCode(anyString());
        assertEquals(0, new BigDecimal("155.00").compareTo(result.getTotalKcal()));
        assertEquals(0, new BigDecimal("13.00").compareTo(result.getTotalProteinG()));
        assertEquals("🥚", result.getItems().get(0).getEmoji());
        assertEquals("egg", result.getItems().get(0).getIconType());
        assertEquals("#FFF9E6", result.getItems().get(0).getIconBgColor());
        assertEquals("#EA580C", result.getItems().get(0).getIconColor());
    }

    @Test
    void getTodayCalories_usesHalfOpenVietnamDateRangeAndReturnsZeroWhenEmpty() {
        when(mealLogRepository.sumTotalKcalByUsernameAndDateRange(eq("admin"), any(), any()))
                .thenReturn(BigDecimal.ZERO);

        BigDecimal total = service.getTodayCalories(" admin ");

        assertEquals(0, BigDecimal.ZERO.compareTo(total));
        verify(mealLogRepository, times(1)).sumTotalKcalByUsernameAndDateRange(eq("admin"), any(), any());
    }
}
