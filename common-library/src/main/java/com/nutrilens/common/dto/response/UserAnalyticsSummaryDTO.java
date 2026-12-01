package com.nutrilens.common.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserAnalyticsSummaryDTO {
    private long totalUsers;
    private long activeUsers;
    private long lockedUsers;
    private long newUsersLast7Days;
    private Map<String, Long> roleDistribution;
    private Map<String, Long> fitnessGoalDistribution;
    private List<LabelCountDTO> topHealthConditions;
    private List<LabelCountDTO> topAllergies;
    private Map<String, Long> dailyRegistrations;
}
