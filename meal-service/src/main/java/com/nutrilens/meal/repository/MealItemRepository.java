package com.nutrilens.meal.repository;

import com.nutrilens.meal.entity.MealItem;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;

@Repository
public interface MealItemRepository extends JpaRepository<MealItem, Long> {
    List<MealItem> findByMealLogId(Long mealLogId);

    @Query("SELECT AVG(mi.confidenceScore) FROM MealItem mi WHERE mi.confidenceScore IS NOT NULL")
    Double findAverageConfidenceScore();

    long countByConfidenceScoreLessThan(BigDecimal threshold);

    @Query("SELECT mi.foodCode, mi.foodName, COUNT(mi), COALESCE(AVG(mi.calculatedKcal), 0), COALESCE(AVG(mi.estimatedWeightG), 0) " +
           "FROM MealItem mi GROUP BY mi.foodCode, mi.foodName ORDER BY COUNT(mi) DESC")
    List<Object[]> findTopScannedFoods(Pageable pageable);
}
