package com.nutrilens.meal.repository;

import com.nutrilens.meal.entity.MealLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface MealLogRepository extends JpaRepository<MealLog, Long> {

    @EntityGraph(attributePaths = "items")
    Optional<MealLog> findWithItemsById(Long id);

    @EntityGraph(attributePaths = "items")
    List<MealLog> findAllByOrderByLoggedAtDesc();

    @EntityGraph(attributePaths = "items")
    Page<MealLog> findAllByOrderByLoggedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = "items")
    List<MealLog> findByUserIdOrderByLoggedAtDesc(Long userId);

    @EntityGraph(attributePaths = "items")
    Page<MealLog> findByUserIdOrderByLoggedAtDesc(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = "items")
    List<MealLog> findByUsernameOrderByLoggedAtDesc(String username);

    @EntityGraph(attributePaths = "items")
    Page<MealLog> findByUsernameOrderByLoggedAtDesc(String username, Pageable pageable);

    List<MealLog> findByUserIdAndLoggedAtBetween(Long userId, LocalDateTime startDate, LocalDateTime endDate);
    List<MealLog> findByUsernameAndLoggedAtBetween(String username, LocalDateTime startDate, LocalDateTime endDate);

    @Query("SELECT COALESCE(SUM(m.totalKcal), 0) FROM MealLog m WHERE " +
           "LOWER(m.username) = LOWER(:username) AND " +
           "m.loggedAt >= :startDate AND m.loggedAt < :endDate")
    BigDecimal sumTotalKcalByUsernameAndDateRange(
            @Param("username") String username,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate);

    @Query("SELECT COALESCE(SUM(m.totalProteinG), 0), COALESCE(SUM(m.totalCarbG), 0), COALESCE(SUM(m.totalFatG), 0) " +
           "FROM MealLog m WHERE LOWER(m.username) = LOWER(:username) AND " +
           "m.loggedAt >= :startDate AND m.loggedAt < :endDate")
    List<Object[]> sumTodayMacrosByUsernameAndDateRange(
            @Param("username") String username,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate);

    @EntityGraph(attributePaths = "items")
    @Query("SELECT m FROM MealLog m WHERE " +
           "(:username IS NULL OR LOWER(m.username) = LOWER(:username)) AND " +
           "(:startDate IS NULL OR m.loggedAt >= :startDate) AND " +
           "(:endDate IS NULL OR m.loggedAt < :endDate) AND " +
           "(:mealType IS NULL OR UPPER(m.mealType) = UPPER(:mealType)) " +
           "ORDER BY m.loggedAt DESC")
    List<MealLog> findFiltered(
            @Param("username") String username,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate,
            @Param("mealType") String mealType);

    @EntityGraph(attributePaths = "items")
    @Query("SELECT m FROM MealLog m WHERE " +
           "(:username IS NULL OR LOWER(m.username) = LOWER(:username)) AND " +
           "(:startDate IS NULL OR m.loggedAt >= :startDate) AND " +
           "(:endDate IS NULL OR m.loggedAt < :endDate) AND " +
           "(:mealType IS NULL OR UPPER(m.mealType) = UPPER(:mealType)) " +
           "ORDER BY m.loggedAt DESC")
    Page<MealLog> findFiltered(
            @Param("username") String username,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate,
            @Param("mealType") String mealType,
            Pageable pageable);

    @Query("SELECT COALESCE(AVG(m.totalKcal), 0) FROM MealLog m")
    BigDecimal findAverageTotalKcal();

    long countByLoggedAtGreaterThanEqual(LocalDateTime startDate);

    List<MealLog> findByLoggedAtGreaterThanEqual(LocalDateTime startDate);

    @Query("SELECT DISTINCT LOWER(m.username) FROM MealLog m WHERE m.loggedAt >= :since")
    List<String> findDistinctActiveUsernamesSince(@Param("since") LocalDateTime since);

    @Query("SELECT UPPER(m.mealType), COUNT(m) FROM MealLog m GROUP BY UPPER(m.mealType)")
    List<Object[]> countByMealType();

    @Query("SELECT COALESCE(AVG(m.totalProteinG), 0), COALESCE(AVG(m.totalCarbG), 0), COALESCE(AVG(m.totalFatG), 0) FROM MealLog m")
    List<Object[]> findAverageMacros();

    List<MealLog> findByLoggedAtGreaterThanEqualAndLoggedAtLessThan(LocalDateTime startDate, LocalDateTime endDate);

    @Query("SELECT m.loggedAt FROM MealLog m WHERE LOWER(m.username) = LOWER(:username) AND m.loggedAt >= :since ORDER BY m.loggedAt DESC")
    List<LocalDateTime> findLoggedTimestampsByUsernameSince(
            @Param("username") String username,
            @Param("since") LocalDateTime since);
}
