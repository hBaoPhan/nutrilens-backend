package com.nutrilens.auth.repository;

import com.nutrilens.auth.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    Optional<User> findByEmailIgnoreCase(String email);
    Optional<User> findByGoogleSub(String googleSub);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    boolean existsByEmailIgnoreCase(String email);
    long countByIsActiveTrue();
    long countByIsActiveFalse();
    long countByCreatedAtGreaterThanEqual(LocalDateTime since);

    @Query("SELECT u FROM User u WHERE " +
           "(:search IS NULL OR LOWER(u.username) LIKE LOWER(CONCAT('%', :search, '%')) " +
           " OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')) " +
           " OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%'))) AND " +
           "(:role IS NULL OR UPPER(u.role) = UPPER(:role)) AND " +
           "(:isActive IS NULL OR u.isActive = :isActive) AND " +
           "(:fitnessGoal IS NULL OR UPPER(u.fitnessGoal) = UPPER(:fitnessGoal)) " +
           "ORDER BY u.createdAt DESC, u.id DESC")
    Page<User> findAdminFiltered(
            @Param("search") String search,
            @Param("role") String role,
            @Param("isActive") Boolean isActive,
            @Param("fitnessGoal") String fitnessGoal,
            Pageable pageable);

    List<User> findByCreatedAtGreaterThanEqual(LocalDateTime since);
}
