package com.nutrilens.meal.controller;

import com.nutrilens.common.exception.ForbiddenException;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.entity.UserClinicalNotification;
import com.nutrilens.meal.job.WeeklyDigestSchedulerJob;
import com.nutrilens.meal.repository.UserClinicalNotificationRepository;
import com.nutrilens.meal.service.DailyAnalyticsProjectionService;
import com.nutrilens.meal.service.MealLogService;
import com.nutrilens.meal.service.UserNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserNotificationControllerSecurityTest {

    @Mock
    private UserClinicalNotificationRepository notificationRepository;
    @Mock
    private MealLogService mealLogService;
    @Mock
    private DailyAnalyticsProjectionService projectionService;
    @Mock
    private WeeklyDigestSchedulerJob weeklyDigestSchedulerJob;

    private UserNotificationController notificationController;
    private MealLogController mealLogController;

    @BeforeEach
    void setUp() {
        UserNotificationService notificationService = new UserNotificationService(notificationRepository);
        notificationController = new UserNotificationController(notificationService);
        mealLogController = new MealLogController(mealLogService);
    }

    @Test
    void markAsRead_blocksCrossUserIdorAccess() {
        UserClinicalNotification aliceNotif = UserClinicalNotification.builder()
                .id(42L)
                .username("alice")
                .title("Cảnh báo")
                .message("Nội dung")
                .isRead(false)
                .build();
        when(notificationRepository.findById(42L)).thenReturn(Optional.of(aliceNotif));

        assertThrows(ForbiddenException.class, () ->
                notificationController.markAsRead(42L, "bob", SecurityHeaderUtils.ROLE_USER));

        verify(notificationRepository, never()).save(any());
    }

    @Test
    void markAsRead_allowsOwnerToMarkRead() {
        UserClinicalNotification aliceNotif = UserClinicalNotification.builder()
                .id(42L)
                .username("alice")
                .notificationType(UserClinicalNotification.TYPE_WATER_GOAL_ACHIEVED)
                .severity(UserClinicalNotification.SEVERITY_INFO)
                .title("Đạt mục tiêu nước")
                .message("Tuyệt vời")
                .isRead(false)
                .build();
        when(notificationRepository.findById(42L)).thenReturn(Optional.of(aliceNotif));
        when(notificationRepository.save(any(UserClinicalNotification.class))).thenAnswer(inv -> inv.getArgument(0));

        var resp = notificationController.markAsRead(42L, "alice", SecurityHeaderUtils.ROLE_USER);
        assertEquals(200, resp.getStatusCode().value());
        assertNotNull(resp.getBody());
        assertTrue(resp.getBody().isRead());
    }

    @Test
    void adminProjectionAndDigestEndpoints_rejectNonAdminUsers() {
        assertThrows(ForbiddenException.class, () ->
                mealLogController.rebuildAnalyticsProjections(90, SecurityHeaderUtils.ROLE_USER));
        assertThrows(ForbiddenException.class, () ->
                mealLogController.triggerWeeklyDigest("alice", SecurityHeaderUtils.ROLE_USER));
    }
}
