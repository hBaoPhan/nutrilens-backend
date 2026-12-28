package com.nutrilens.meal.dto;

import com.nutrilens.common.dto.response.LabelCountDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminSystemStatsResponseDTO {
    private long totalFoods;
    private long totalMealLogs;
    private long totalUsers;
    private long totalTips;
    private BigDecimal averageKcalPerMeal;
    private String springBootStatus;
    private String aiServiceStatus;
    private String databaseStatus;

    // Extended analytics metrics
    private long activeUsersCount;
    private long lockedUsersCount;
    private long newUsersLast7Days;
    private long dauCount;
    private long wauCount;
    private long todayMealLogs;
    private BigDecimal averageAiConfidence;
    private long lowConfidenceItemsCount;
    private BigDecimal waterGoalCompletionRate;
    private long totalChatConversations;
    private long totalChatMessages;
    private boolean projectionBacked;

    private List<DailyTrendPointDTO> dailyActivityTrend;
    private List<TopFoodStatDTO> topScannedFoods;
    private Map<String, Long> mealTypeDistribution;
    private Map<String, Long> fitnessGoalDistribution;
    private Map<String, Long> roleDistribution;
    private MacroAverageDTO macroAverageBreakdown;
    private List<LabelCountDTO> topHealthConditions;
    private List<LabelCountDTO> topAllergies;
    private Map<String, String> serviceHealth;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyTrendPointDTO {
        private String date;
        private long mealScans;
        private long newUsers;
        private BigDecimal avgKcal;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TopFoodStatDTO {
        private String foodCode;
        private String foodName;
        private long scanCount;
        private BigDecimal avgKcal;
        private BigDecimal avgWeightG;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MacroAverageDTO {
        private BigDecimal proteinG;
        private BigDecimal carbG;
        private BigDecimal fatG;
    }
}
