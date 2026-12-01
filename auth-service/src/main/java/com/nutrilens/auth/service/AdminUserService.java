package com.nutrilens.auth.service;

import com.nutrilens.auth.dto.AdminUserPageResponseDTO;
import com.nutrilens.auth.dto.AdminUserResponseDTO;
import com.nutrilens.auth.dto.UpdateUserRoleRequestDTO;
import com.nutrilens.auth.dto.UpdateUserStatusRequestDTO;
import com.nutrilens.common.dto.response.UserAnalyticsSummaryDTO;
import org.springframework.data.domain.Pageable;

public interface AdminUserService {

    AdminUserPageResponseDTO getUsers(String search, String role, Boolean isActive, String fitnessGoal, Pageable pageable);

    AdminUserResponseDTO getUserById(Long id);

    AdminUserResponseDTO updateUserRole(Long id, UpdateUserRoleRequestDTO request, String actorUsername);

    AdminUserResponseDTO updateUserStatus(Long id, UpdateUserStatusRequestDTO request, String actorUsername);

    UserAnalyticsSummaryDTO getUserAnalyticsSummary(int days);
}
