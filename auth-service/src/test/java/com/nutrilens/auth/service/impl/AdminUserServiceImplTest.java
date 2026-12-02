package com.nutrilens.auth.service.impl;

import com.nutrilens.auth.dto.AdminUserResponseDTO;
import com.nutrilens.auth.dto.UpdateUserRoleRequestDTO;
import com.nutrilens.auth.dto.UpdateUserStatusRequestDTO;
import com.nutrilens.auth.entity.User;
import com.nutrilens.auth.repository.RefreshTokenRepository;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.common.dto.response.UserAnalyticsSummaryDTO;
import com.nutrilens.common.exception.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private AdminUserServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminUserServiceImpl(userRepository, refreshTokenRepository);
    }

    @Test
    void getUserById_computesBmiAccurately() {
        User user = User.builder()
                .id(1L)
                .username("user1")
                .email("u1@test.com")
                .fullName("User One")
                .weightKg(new BigDecimal("68.00"))
                .heightCm(new BigDecimal("170.00"))
                .role("ROLE_USER")
                .isActive(true)
                .build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        AdminUserResponseDTO dto = service.getUserById(1L);
        assertEquals(new BigDecimal("23.5"), dto.getBmi());
        assertEquals("user1", dto.getUsername());
    }

    @Test
    void updateUserRole_preventsAdminSelfDemotion() {
        User admin = User.builder().id(1L).username("admin").role("ROLE_ADMIN").isActive(true).build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        assertThrows(BadRequestException.class, () ->
                service.updateUserRole(1L, new UpdateUserRoleRequestDTO("ROLE_USER"), "admin"));
    }

    @Test
    void updateUserStatus_lockRevokesAllRefreshTokens() {
        User target = User.builder().id(2L).username("user2").role("ROLE_USER").isActive(true).build();
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(refreshTokenRepository.revokeAllActiveByUserId(2L)).thenReturn(2);

        AdminUserResponseDTO updated = service.updateUserStatus(
                2L, new UpdateUserStatusRequestDTO(false, "Violation"), "admin");

        assertFalse(updated.getIsActive());
        verify(refreshTokenRepository, times(1)).revokeAllActiveByUserId(2L);
    }

    @Test
    void getUserAnalyticsSummary_aggregatesClinicalConditionsAndGoals() {
        User u1 = User.builder()
                .id(1L).username("u1").role("ROLE_USER").isActive(true)
                .fitnessGoal("LOSE_WEIGHT")
                .healthConditions("Tiểu đường, Cao huyết áp")
                .allergies("Hải sản")
                .createdAt(LocalDateTime.now())
                .build();
        User u2 = User.builder()
                .id(2L).username("u2").role("ROLE_ADMIN").isActive(false)
                .fitnessGoal("GAIN_WEIGHT")
                .healthConditions("tiểu đường, không")
                .allergies("Hải sản, Đậu phộng")
                .createdAt(LocalDateTime.now().minusDays(20))
                .build();

        when(userRepository.findAll()).thenReturn(List.of(u1, u2));

        UserAnalyticsSummaryDTO summary = service.getUserAnalyticsSummary(7);
        assertEquals(2L, summary.getTotalUsers());
        assertEquals(1L, summary.getActiveUsers());
        assertEquals(1L, summary.getLockedUsers());
        assertEquals(1L, summary.getNewUsersLast7Days());
        assertEquals(1L, summary.getFitnessGoalDistribution().get("LOSE_WEIGHT"));
        assertEquals(1L, summary.getFitnessGoalDistribution().get("GAIN_WEIGHT"));
        assertEquals(2L, summary.getTopHealthConditions().get(0).getCount());
        assertEquals(2L, summary.getTopAllergies().get(0).getCount());
    }
}
