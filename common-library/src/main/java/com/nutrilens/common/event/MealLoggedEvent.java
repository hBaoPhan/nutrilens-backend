package com.nutrilens.common.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MealLoggedEvent {

    @Builder.Default
    private String eventId = UUID.randomUUID().toString();

    @Builder.Default
    private int schemaVersion = 1;

    @Builder.Default
    private Instant occurredAt = Instant.now();

    private String username;
    private Long userId;
    private Long mealLogId;
    private String mealType;
    private String action; // CREATED, UPDATED, DELETED
    private BigDecimal mealKcal;
    private BigDecimal mealProteinG;
    private BigDecimal mealCarbG;
    private BigDecimal mealFatG;
    private BigDecimal todayTotalKcal;
    private BigDecimal todayTotalProteinG;
    private BigDecimal todayTotalCarbG;
    private BigDecimal todayTotalFatG;
    private String logDate; // yyyy-MM-dd
    private List<String> foodCodes;
    private List<String> foodNames;
}
