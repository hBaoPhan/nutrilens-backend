package com.nutrilens.meal.repository;

import com.nutrilens.meal.entity.DailyWaterIntake;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface DailyWaterIntakeRepository extends JpaRepository<DailyWaterIntake, Long> {

    Optional<DailyWaterIntake> findByUsernameIgnoreCaseAndLogDate(String username, LocalDate logDate);

    List<DailyWaterIntake> findByUsernameIgnoreCaseAndLogDateBetweenOrderByLogDateDesc(
            String username, LocalDate startDate, LocalDate endDate);

    List<DailyWaterIntake> findByLogDate(LocalDate logDate);

    @Query("SELECT DISTINCT LOWER(w.username) FROM DailyWaterIntake w WHERE w.logDate >= :sinceDate AND w.amountMl > 0")
    List<String> findActiveWaterUsernamesSince(@Param("sinceDate") LocalDate sinceDate);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO daily_water_intake (user_id, username, log_date, amount_ml, goal_ml, version)
            VALUES (:userId, :username, :logDate, LEAST(10000, GREATEST(0, :deltaMl)), :goalMl, 0)
            ON DUPLICATE KEY UPDATE
                amount_ml = LEAST(10000, GREATEST(0, amount_ml + :deltaMl)),
                goal_ml = IF(:updateGoal = 1, :goalMl, goal_ml),
                version = version + 1,
                updated_at = CURRENT_TIMESTAMP
            """, nativeQuery = true)
    void upsertAtomicDelta(
            @Param("userId") Long userId,
            @Param("username") String username,
            @Param("logDate") LocalDate logDate,
            @Param("deltaMl") int deltaMl,
            @Param("goalMl") int goalMl,
            @Param("updateGoal") int updateGoal);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO daily_water_intake (user_id, username, log_date, amount_ml, goal_ml, version)
            VALUES (:userId, :username, :logDate, 0, :goalMl, 0)
            ON DUPLICATE KEY UPDATE
                amount_ml = 0,
                version = version + 1,
                updated_at = CURRENT_TIMESTAMP
            """, nativeQuery = true)
    void resetAtomic(
            @Param("userId") Long userId,
            @Param("username") String username,
            @Param("logDate") LocalDate logDate,
            @Param("goalMl") int goalMl);
}
