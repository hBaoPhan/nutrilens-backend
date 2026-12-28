package com.nutrilens.meal.service;

import com.nutrilens.common.exception.EntityNotFoundException;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.dto.NotificationInboxResponseDTO;
import com.nutrilens.meal.dto.UserNotificationResponseDTO;
import com.nutrilens.meal.entity.UserClinicalNotification;
import com.nutrilens.meal.repository.UserClinicalNotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserNotificationService {

    private final UserClinicalNotificationRepository notificationRepository;

    @Transactional(readOnly = true)
    public NotificationInboxResponseDTO getInbox(String username, int limit) {
        int safeLimit = Math.min(50, Math.max(1, limit));
        String cleanUser = username.trim();
        long unreadCount = notificationRepository.countByUsernameIgnoreCaseAndIsReadFalse(cleanUser);
        List<UserNotificationResponseDTO> items = notificationRepository
                .findByUsernameIgnoreCaseOrderByCreatedAtDesc(cleanUser, PageRequest.of(0, safeLimit))
                .stream()
                .map(this::toDto)
                .collect(Collectors.toList());

        return NotificationInboxResponseDTO.builder()
                .unreadCount(unreadCount)
                .items(items)
                .build();
    }

    @Transactional
    public UserNotificationResponseDTO markAsRead(Long id, String authenticatedUsername, String authenticatedRole) {
        UserClinicalNotification entity = notificationRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Notification not found with ID: " + id));
        SecurityHeaderUtils.assertOwnerOrAdmin(entity.getUsername(), authenticatedUsername, authenticatedRole);
        if (!Boolean.TRUE.equals(entity.getIsRead())) {
            entity.setIsRead(true);
            entity = notificationRepository.save(entity);
        }
        return toDto(entity);
    }

    @Transactional
    public int markAllAsRead(String authenticatedUsername) {
        return notificationRepository.markAllAsReadByUsername(authenticatedUsername.trim());
    }

    private UserNotificationResponseDTO toDto(UserClinicalNotification entity) {
        return UserNotificationResponseDTO.builder()
                .id(entity.getId())
                .notificationType(entity.getNotificationType())
                .severity(entity.getSeverity())
                .title(entity.getTitle())
                .message(entity.getMessage())
                .referenceId(entity.getReferenceId())
                .read(Boolean.TRUE.equals(entity.getIsRead()))
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
