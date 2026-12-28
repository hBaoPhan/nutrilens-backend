package com.nutrilens.nutrition.repository;

import com.nutrilens.nutrition.entity.FoodAllergenProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface FoodAllergenProfileRepository extends JpaRepository<FoodAllergenProfile, Long> {
    List<FoodAllergenProfile> findByFoodCodeIn(Collection<String> foodCodes);
    List<FoodAllergenProfile> findByFoodCode(String foodCode);
}
