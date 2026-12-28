package com.nutrilens.meal.repository;

import com.nutrilens.meal.entity.UserClinicalNotification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UserClinicalNotificationRepository extends JpaRepository<UserClinicalNotification, Long> {

    List<UserClinicalNotification> findByUsernameIgnoreCaseOrderByCreatedAtDesc(String username, Pageable pageable);

    long countByUsernameIgnoreCaseAndIsReadFalse(String username);

    @Modifying
    @Query("UPDATE UserClinicalNotification n SET n.isRead = true WHERE LOWER(n.username) = LOWER(:username) AND n.isRead = false")
    int markAllAsReadByUsername(@Param("username") String username);
}
