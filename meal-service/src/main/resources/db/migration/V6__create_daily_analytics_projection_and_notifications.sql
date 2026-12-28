-- V6: CQRS Daily Admin Analytics Projection + Event-Driven Clinical & Goal Notifications

CREATE TABLE IF NOT EXISTS daily_meal_analytics_projection (
    stat_date DATE NOT NULL PRIMARY KEY,
    meal_scans BIGINT NOT NULL DEFAULT 0,
    total_kcal DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    total_protein_g DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    total_carb_g DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    total_fat_g DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    breakfast_count BIGINT NOT NULL DEFAULT 0,
    lunch_count BIGINT NOT NULL DEFAULT 0,
    dinner_count BIGINT NOT NULL DEFAULT 0,
    snack_count BIGINT NOT NULL DEFAULT 0,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS user_clinical_notifications (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NULL,
    username VARCHAR(50) NOT NULL,
    notification_type VARCHAR(40) NOT NULL,
    severity VARCHAR(16) NOT NULL DEFAULT 'INFO',
    title VARCHAR(160) NOT NULL,
    message VARCHAR(500) NOT NULL,
    reference_id BIGINT NULL,
    is_read TINYINT(1) NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_user_notif_user_read_created (username, is_read, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
