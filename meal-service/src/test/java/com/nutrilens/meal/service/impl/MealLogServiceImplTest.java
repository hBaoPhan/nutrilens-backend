package com.nutrilens.meal.service.impl;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.LabelCountDTO;
import com.nutrilens.common.dto.response.UserAnalyticsSummaryDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.meal.client.AuthServiceClient;
import com.nutrilens.meal.client.NutritionServiceClient;
import com.nutrilens.meal.dto.AdminSystemStatsResponseDTO;
import com.nutrilens.meal.dto.CreateMealItemRequestDTO;
import com.nutrilens.meal.dto.CreateMealLogRequestDTO;
import com.nutrilens.meal.dto.ExternalFoodDiscoveryDTO;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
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
        verifyNoMoreInteractions(nutritionServiceClient);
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

    @Test
    void getAdminSystemStats_aggregatesMultiServiceAnalyticsAndTrends() {
        when(mealLogRepository.count()).thenReturn(15L);
        when(mealLogRepository.countByLoggedAtGreaterThanEqual(any())).thenReturn(4L);
        when(mealLogRepository.findAverageTotalKcal()).thenReturn(new BigDecimal("540.25"));
        when(mealLogRepository.findDistinctActiveUsernamesSince(any())).thenReturn(List.of("baophan", "admin"));
        when(mealLogRepository.countByMealType()).thenReturn(List.of(
                new Object[]{"LUNCH", 9L},
                new Object[]{"DINNER", 6L}
        ));
        when(mealLogRepository.findAverageMacros()).thenReturn(List.<Object[]>of(
                new Object[]{28.5, 62.0, 18.2}
        ));
        when(mealLogRepository.findByLoggedAtGreaterThanEqual(any())).thenReturn(List.of(
                MealLog.builder().loggedAt(LocalDateTime.now()).totalKcal(new BigDecimal("600.0")).build()
        ));

        when(mealItemRepository.findAverageConfidenceScore()).thenReturn(0.912);
        when(mealItemRepository.countByConfidenceScoreLessThan(any())).thenReturn(2L);
        when(mealItemRepository.findTopScannedFoods(any())).thenReturn(List.<Object[]>of(
                new Object[]{"VIET_PHO_BO", "Phở Bò", 8L, 480.0, 520.0}
        ));

        when(authServiceClient.getUserAnalyticsSummary(7)).thenReturn(UserAnalyticsSummaryDTO.builder()
                .totalUsers(10L)
                .activeUsers(9L)
                .lockedUsers(1L)
                .newUsersLast7Days(3L)
                .fitnessGoalDistribution(Map.of("LOSE_WEIGHT", 5L, "MAINTAIN", 5L))
                .topHealthConditions(List.of(LabelCountDTO.builder().label("Tiểu đường").count(2L).build()))
                .topAllergies(List.of(LabelCountDTO.builder().label("Hải sản").count(3L).build()))
                .dailyRegistrations(Map.of())
                .build());
        when(nutritionServiceClient.getNutritionCounts()).thenReturn(Map.of("totalFoods", 40L, "totalTips", 12L));

        AdminSystemStatsResponseDTO stats = service.getAdminSystemStats(7);

        assertEquals(10L, stats.getTotalUsers());
        assertEquals(9L, stats.getActiveUsersCount());
        assertEquals(1L, stats.getLockedUsersCount());
        assertEquals(40L, stats.getTotalFoods());
        assertEquals(15L, stats.getTotalMealLogs());
        assertEquals(4L, stats.getTodayMealLogs());
        assertEquals(new BigDecimal("91.2"), stats.getAverageAiConfidence());
        assertEquals(2L, stats.getLowConfidenceItemsCount());
        assertEquals(7, stats.getDailyActivityTrend().size());
        assertEquals(1, stats.getTopScannedFoods().size());
        assertEquals("VIET_PHO_BO", stats.getTopScannedFoods().get(0).getFoodCode());
        assertEquals("UP", stats.getSpringBootStatus());
    }

    @Test
    void createMealLog_savesExternalGeminiDishWithNullFoodDensityIdAndSanitizedName() {
        when(authServiceClient.getUserSummary("baophan"))
                .thenReturn(UserSummaryDTO.builder().id(2L).username("baophan").build());
        when(nutritionServiceClient.getFoodsByCodes(anyList())).thenReturn(List.of());
        when(mealLogRepository.save(any(MealLog.class))).thenAnswer(inv -> {
            MealLog m = inv.getArgument(0);
            if (m.getId() == null) m.setId(22L);
            return m;
        });
        when(mealItemRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        CreateMealItemRequestDTO externalItem = CreateMealItemRequestDTO.builder()
                .foodCode("CUSTOM_BUN_RIEU")
                .foodName("<script>alert(1)</script>Bún Riêu Cua")
                .rawVolumeCm3(new BigDecimal("420.00"))
                .effectiveVolumeCm3(new BigDecimal("420.00"))
                .estimatedWeightG(new BigDecimal("400.00"))
                .calculatedKcal(new BigDecimal("480.00"))
                .proteinG(new BigDecimal("28.00"))
                .carbG(new BigDecimal("55.00"))
                .fatG(new BigDecimal("14.00"))
                .recognitionSource("GEMINI_EXTERNAL")
                .aiEstimated(true)
                .build();

        CreateMealLogRequestDTO req = CreateMealLogRequestDTO.builder()
                .username("baophan")
                .mealType("LUNCH")
                .totalKcal(new BigDecimal("480.00"))
                .items(List.of(externalItem))
                .build();

        MealLogResponseDTO result = service.createMealLog(req);

        assertNull(result.getItems().get(0).getFoodDensityId());
        assertEquals("Bún Riêu Cua", result.getItems().get(0).getFoodName());
        assertEquals("GEMINI_EXTERNAL", result.getItems().get(0).getRecognitionSource());
        assertEquals(Boolean.TRUE, result.getItems().get(0).getAiEstimated());
    }

    @Test
    void getExternalFoodDiscoveries_aggregatesPer100gAndChecksCatalogOverlap() {
        LocalDateTime now = LocalDateTime.now();
        when(mealItemRepository.findExternalFoodDiscoveries(any())).thenReturn(List.<Object[]>of(
                new Object[]{"CUSTOM_BUN_RIEU", "Bún Riêu Cua", 6L, 4L, 480.0, 400.0, 420.0, 28.0, 56.0, 12.0, now}
        ));
        when(nutritionServiceClient.getFoodsByCodes(anyList())).thenReturn(List.of());

        List<ExternalFoodDiscoveryDTO> discoveries = service.getExternalFoodDiscoveries(10);

        assertEquals(1, discoveries.size());
        assertEquals("CUSTOM_BUN_RIEU", discoveries.get(0).getFoodCode());
        assertEquals(6L, discoveries.get(0).getScanCount());
        assertEquals(4L, discoveries.get(0).getUniqueUsersCount());
        assertEquals(0, new BigDecimal("120.0").compareTo(discoveries.get(0).getAvgKcalPer100g()));
        assertFalse(discoveries.get(0).isAlreadyInCatalog());
    }
}
