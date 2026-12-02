package com.nutrilens.auth.service.impl;

import com.nutrilens.auth.dto.AdminUserPageResponseDTO;
import com.nutrilens.auth.dto.AdminUserResponseDTO;
import com.nutrilens.auth.dto.UpdateUserRoleRequestDTO;
import com.nutrilens.auth.dto.UpdateUserStatusRequestDTO;
import com.nutrilens.auth.entity.User;
import com.nutrilens.auth.repository.RefreshTokenRepository;
import com.nutrilens.auth.repository.UserRepository;
import com.nutrilens.auth.security.TokenBlacklistService;
import com.nutrilens.auth.service.AdminUserService;
import com.nutrilens.common.dto.response.LabelCountDTO;
import com.nutrilens.common.dto.response.UserAnalyticsSummaryDTO;
import com.nutrilens.common.exception.BadRequestException;
import com.nutrilens.common.exception.EntityNotFoundException;
import com.nutrilens.common.security.SecurityHeaderUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminUserServiceImpl implements AdminUserService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Set<String> IGNORED_CLINICAL_TOKENS = Set.of(
            "none", "n/a", "na", "null", "không", "khong", "không có", "khong co", "-"
    );

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;

    @Autowired(required = false)
    private TokenBlacklistService tokenBlacklistService;

    @Override
    @Transactional(readOnly = true)
    public AdminUserPageResponseDTO getUsers(
            String search, String role, Boolean isActive, String fitnessGoal, Pageable pageable) {
        String cleanSearch = normalizeFilter(search);
        String cleanRole = normalizeFilter(role);
        String cleanGoal = normalizeFilter(fitnessGoal);

        Page<User> page = userRepository.findAdminFiltered(cleanSearch, cleanRole, isActive, cleanGoal, pageable);
        List<AdminUserResponseDTO> items = page.getContent().stream()
                .map(this::mapToAdminDTO)
                .collect(Collectors.toList());

        return AdminUserPageResponseDTO.builder()
                .content(items)
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public AdminUserResponseDTO getUserById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + id));
        return mapToAdminDTO(user);
    }

    @Override
    @Transactional
    public AdminUserResponseDTO updateUserRole(Long id, UpdateUserRoleRequestDTO request, String actorUsername) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + id));

        String targetRole = request.getRole().trim().toUpperCase();
        if (actorUsername != null
                && actorUsername.trim().equalsIgnoreCase(user.getUsername())
                && !SecurityHeaderUtils.ROLE_ADMIN.equalsIgnoreCase(targetRole)) {
            throw new BadRequestException("Administrators cannot demote their own account");
        }

        String previousRole = user.getRole();
        user.setRole(targetRole);
        User saved = userRepository.save(user);

        log.info("[AUDIT] Admin '{}' changed role of user '{}' (id={}) from '{}' to '{}'",
                actorUsername, saved.getUsername(), saved.getId(), previousRole, targetRole);
        return mapToAdminDTO(saved);
    }

    @Override
    @Transactional
    public AdminUserResponseDTO updateUserStatus(Long id, UpdateUserStatusRequestDTO request, String actorUsername) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + id));

        boolean nextActive = Boolean.TRUE.equals(request.getIsActive());
        if (actorUsername != null
                && actorUsername.trim().equalsIgnoreCase(user.getUsername())
                && !nextActive) {
            throw new BadRequestException("Administrators cannot lock their own account");
        }

        user.setIsActive(nextActive);
        User saved = userRepository.save(user);

        if (!nextActive) {
            if (tokenBlacklistService != null) {
                var activeTokens = refreshTokenRepository.findByUserIdAndRevokedFalse(saved.getId());
                tokenBlacklistService.blacklistRefreshTokens(activeTokens);
            }
            int revokedCount = refreshTokenRepository.revokeAllActiveByUserId(saved.getId());
            log.info("[AUDIT] Admin '{}' LOCKED user '{}' (id={}), revoked {} refresh tokens & blacklisted active JWTs. Reason: {}",
                    actorUsername, saved.getUsername(), saved.getId(), revokedCount,
                    request.getReason() != null ? request.getReason().trim() : "N/A");
        } else {
            log.info("[AUDIT] Admin '{}' UNLOCKED user '{}' (id={})",
                    actorUsername, saved.getUsername(), saved.getId());
        }

        return mapToAdminDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public UserAnalyticsSummaryDTO getUserAnalyticsSummary(int days) {
        int safeDays = Math.min(90, Math.max(1, days));
        LocalDate today = LocalDate.now(VN_ZONE);
        LocalDate startDate = today.minusDays(safeDays - 1L);
        LocalDateTime sevenDaysAgo = today.minusDays(6L).atStartOfDay();

        List<User> allUsers = userRepository.findAll();
        long totalUsers = allUsers.size();
        long activeUsers = 0L;
        long lockedUsers = 0L;
        long newUsersLast7Days = 0L;

        Map<String, Long> roleDist = new LinkedHashMap<>();
        roleDist.put("ROLE_USER", 0L);
        roleDist.put("ROLE_NUTRITIONIST", 0L);
        roleDist.put("ROLE_ADMIN", 0L);

        Map<String, Long> goalDist = new LinkedHashMap<>();
        goalDist.put("LOSE_WEIGHT", 0L);
        goalDist.put("MAINTAIN", 0L);
        goalDist.put("GAIN_WEIGHT", 0L);

        Map<String, Long> dailyRegs = new LinkedHashMap<>();
        for (int i = 0; i < safeDays; i++) {
            dailyRegs.put(startDate.plusDays(i).toString(), 0L);
        }

        Map<String, Long> conditionCounts = new HashMap<>();
        Map<String, Long> allergyCounts = new HashMap<>();

        for (User u : allUsers) {
            if (Boolean.TRUE.equals(u.getIsActive())) {
                activeUsers++;
            } else {
                lockedUsers++;
            }

            if (u.getCreatedAt() != null) {
                if (!u.getCreatedAt().isBefore(sevenDaysAgo)) {
                    newUsersLast7Days++;
                }
                LocalDate createdDate = u.getCreatedAt().toLocalDate();
                String dateKey = createdDate.toString();
                if (dailyRegs.containsKey(dateKey)) {
                    dailyRegs.put(dateKey, dailyRegs.get(dateKey) + 1L);
                }
            }

            String role = (u.getRole() != null && !u.getRole().isBlank()) ? u.getRole().trim().toUpperCase() : "ROLE_USER";
            roleDist.merge(role, 1L, Long::sum);

            String goal = (u.getFitnessGoal() != null && !u.getFitnessGoal().isBlank())
                    ? u.getFitnessGoal().trim().toUpperCase()
                    : "MAINTAIN";
            goalDist.merge(goal, 1L, Long::sum);

            accumulateClinicalTokens(u.getHealthConditions(), conditionCounts);
            accumulateClinicalTokens(u.getAllergies(), allergyCounts);
        }

        return UserAnalyticsSummaryDTO.builder()
                .totalUsers(totalUsers)
                .activeUsers(activeUsers)
                .lockedUsers(lockedUsers)
                .newUsersLast7Days(newUsersLast7Days)
                .roleDistribution(roleDist)
                .fitnessGoalDistribution(goalDist)
                .topHealthConditions(toTopLabelCounts(conditionCounts, 8))
                .topAllergies(toTopLabelCounts(allergyCounts, 8))
                .dailyRegistrations(dailyRegs)
                .build();
    }

    private void accumulateClinicalTokens(String rawValue, Map<String, Long> counts) {
        if (rawValue == null || rawValue.isBlank()) {
            return;
        }
        String[] parts = rawValue.split("[,;|/]");
        Set<String> dedupPerUser = new HashSet<>();
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String lower = trimmed.toLowerCase(Locale.ROOT);
            if (IGNORED_CLINICAL_TOKENS.contains(lower)) {
                continue;
            }
            if (dedupPerUser.add(lower)) {
                String displayLabel = Character.toUpperCase(trimmed.charAt(0)) + trimmed.substring(1);
                counts.merge(displayLabel, 1L, Long::sum);
            }
        }
    }

    private List<LabelCountDTO> toTopLabelCounts(Map<String, Long> counts, int limit) {
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(limit)
                .map(e -> LabelCountDTO.builder().label(e.getKey()).count(e.getValue()).build())
                .collect(Collectors.toList());
    }

    private String normalizeFilter(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty() || "ALL".equalsIgnoreCase(trimmed)) {
            return null;
        }
        return trimmed;
    }

    private AdminUserResponseDTO mapToAdminDTO(User user) {
        return AdminUserResponseDTO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole())
                .isActive(user.getIsActive())
                .gender(user.getGender())
                .age(user.getAge())
                .weightKg(user.getWeightKg())
                .heightCm(user.getHeightCm())
                .bmi(computeBmi(user.getWeightKg(), user.getHeightCm()))
                .dailyCalorieGoal(user.getDailyCalorieGoal())
                .activityLevel(user.getActivityLevel())
                .fitnessGoal(user.getFitnessGoal())
                .healthConditions(user.getHealthConditions())
                .allergies(user.getAllergies())
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .build();
    }

    private BigDecimal computeBmi(BigDecimal weightKg, BigDecimal heightCm) {
        if (weightKg == null || heightCm == null
                || weightKg.compareTo(BigDecimal.ZERO) <= 0
                || heightCm.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        BigDecimal heightM = heightCm.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        BigDecimal heightSq = heightM.multiply(heightM);
        if (heightSq.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        return weightKg.divide(heightSq, 1, RoundingMode.HALF_UP);
    }
}
