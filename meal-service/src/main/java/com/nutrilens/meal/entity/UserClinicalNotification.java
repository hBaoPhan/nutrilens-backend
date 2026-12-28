package com.nutrilens.meal.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_clinical_notifications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserClinicalNotification {

    public static final String TYPE_CLINICAL_RISK_ALERT = "CLINICAL_RISK_ALERT";
    public static final String TYPE_CALORIE_GOAL_EXCEEDED = "CALORIE_GOAL_EXCEEDED";
    public static final String TYPE_WATER_GOAL_ACHIEVED = "WATER_GOAL_ACHIEVED";
    public static final String TYPE_STREAK_MILESTONE = "STREAK_MILESTONE";

    public static final String SEVERITY_INFO = "INFO";
    public static final String SEVERITY_WARNING = "WARNING";
    public static final String SEVERITY_CRITICAL = "CRITICAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "username", nullable = false, length = 50)
    private String username;

    @Column(name = "notification_type", nullable = false, length = 40)
    private String notificationType;

    @Column(name = "severity", nullable = false, length = 16)
    @Builder.Default
    private String severity = SEVERITY_INFO;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "message", nullable = false, length = 500)
    private String message;

    @Column(name = "reference_id")
    private Long referenceId;

    @Column(name = "is_read", nullable = false)
    @Builder.Default
    private Boolean isRead = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.isRead == null) {
            this.isRead = false;
        }
        if (this.severity == null || this.severity.isBlank()) {
            this.severity = SEVERITY_INFO;
        }
    }
}
