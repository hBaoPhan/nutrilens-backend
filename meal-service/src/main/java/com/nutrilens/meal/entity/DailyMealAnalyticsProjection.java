package com.nutrilens.meal.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "daily_meal_analytics_projection")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DailyMealAnalyticsProjection {

    @Id
    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    @Column(name = "meal_scans", nullable = false)
    @Builder.Default
    private Long mealScans = 0L;

    @Column(name = "total_kcal", nullable = false, precision = 14, scale = 2)
    @Builder.Default
    private BigDecimal totalKcal = BigDecimal.ZERO;

    @Column(name = "total_protein_g", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal totalProteinG = BigDecimal.ZERO;

    @Column(name = "total_carb_g", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal totalCarbG = BigDecimal.ZERO;

    @Column(name = "total_fat_g", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal totalFatG = BigDecimal.ZERO;

    @Column(name = "breakfast_count", nullable = false)
    @Builder.Default
    private Long breakfastCount = 0L;

    @Column(name = "lunch_count", nullable = false)
    @Builder.Default
    private Long lunchCount = 0L;

    @Column(name = "dinner_count", nullable = false)
    @Builder.Default
    private Long dinnerCount = 0L;

    @Column(name = "snack_count", nullable = false)
    @Builder.Default
    private Long snackCount = 0L;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    protected void onTouch() {
        this.updatedAt = LocalDateTime.now();
    }
}
