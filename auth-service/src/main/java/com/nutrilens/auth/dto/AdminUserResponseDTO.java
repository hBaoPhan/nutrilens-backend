package com.nutrilens.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminUserResponseDTO {
    private Long id;
    private String username;
    private String email;
    private String fullName;
    private String role;
    private Boolean isActive;
    private String gender;
    private Integer age;
    private BigDecimal weightKg;
    private BigDecimal heightCm;
    private BigDecimal bmi;
    private Integer dailyCalorieGoal;
    private String activityLevel;
    private String fitnessGoal;
    private String healthConditions;
    private String allergies;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
