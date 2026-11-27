package com.nutrilens.meal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "daily_water_intake",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_water_user_date", columnNames = {"username", "log_date"})
    },
    indexes = {
        @Index(name = "idx_water_username_date", columnList = "username, log_date")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DailyWaterIntake {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    @Builder.Default
    private Long userId = 0L;

    @Column(name = "username", nullable = false, length = 50)
    private String username;

    @Column(name = "log_date", nullable = false)
    private LocalDate logDate;

    @Column(name = "amount_ml", nullable = false)
    @Builder.Default
    private Integer amountMl = 0;

    @Column(name = "goal_ml", nullable = false)
    @Builder.Default
    private Integer goalMl = 2300;

    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Long version = 0L;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
