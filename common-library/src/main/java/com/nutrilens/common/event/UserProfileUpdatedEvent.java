package com.nutrilens.common.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserProfileUpdatedEvent {

    @Builder.Default
    private String eventId = UUID.randomUUID().toString();

    @Builder.Default
    private int schemaVersion = 1;

    @Builder.Default
    private Instant occurredAt = Instant.now();

    private Long userId;
    private String username;
    private String email;
    private String fullName;
    private String role;
    private BigDecimal weightKg;
    private BigDecimal heightCm;
    private Integer dailyCalorieGoal;
    private String gender;
    private Integer age;
    private String activityLevel;
    private String fitnessGoal;
    private String healthConditions;
    private String allergies;
}
