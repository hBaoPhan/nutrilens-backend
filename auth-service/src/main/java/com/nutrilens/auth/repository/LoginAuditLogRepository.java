package com.nutrilens.auth.repository;

import com.nutrilens.auth.entity.LoginAuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;

@Repository
public interface LoginAuditLogRepository extends JpaRepository<LoginAuditLog, Long> {

    Page<LoginAuditLog> findAllByOrderByLoggedAtDesc(Pageable pageable);

    Page<LoginAuditLog> findByUsernameIgnoreCaseOrderByLoggedAtDesc(String username, Pageable pageable);

    Page<LoginAuditLog> findByEventTypeIgnoreCaseOrderByLoggedAtDesc(String eventType, Pageable pageable);

    Page<LoginAuditLog> findByUsernameIgnoreCaseAndEventTypeIgnoreCaseOrderByLoggedAtDesc(
            String username, String eventType, Pageable pageable);

    boolean existsByUserIdAndEventTypeIn(Long userId, Collection<String> eventTypes);

    boolean existsByUserIdAndDeviceNameAndPlatformAndEventTypeIn(
            Long userId, String deviceName, String platform, Collection<String> eventTypes);
}
