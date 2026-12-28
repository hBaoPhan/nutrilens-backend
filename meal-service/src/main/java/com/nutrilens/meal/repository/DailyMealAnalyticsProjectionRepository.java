package com.nutrilens.meal.repository;

import com.nutrilens.meal.entity.DailyMealAnalyticsProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface DailyMealAnalyticsProjectionRepository extends JpaRepository<DailyMealAnalyticsProjection, LocalDate> {

    List<DailyMealAnalyticsProjection> findByStatDateBetweenOrderByStatDateAsc(LocalDate startDate, LocalDate endDate);
}
