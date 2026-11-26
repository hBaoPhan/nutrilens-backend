CREATE TABLE IF NOT EXISTS meal_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    username VARCHAR(50) NOT NULL,
    meal_type VARCHAR(20) NOT NULL,
    logged_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    total_volume_cm3 DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    total_weight_g DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    total_kcal DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    total_protein_g DECIMAL(6, 2) NOT NULL DEFAULT 0.00,
    total_carb_g DECIMAL(6, 2) NOT NULL DEFAULT 0.00,
    total_fat_g DECIMAL(6, 2) NOT NULL DEFAULT 0.00,
    ar_snapshot_url VARCHAR(500),
    user_notes VARCHAR(2000),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_meal_user_logged (user_id, logged_at),
    INDEX idx_meal_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS meal_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    meal_log_id BIGINT NOT NULL,
    food_density_id BIGINT NOT NULL,
    food_code VARCHAR(50) NOT NULL,
    food_name VARCHAR(150) NOT NULL,
    raw_volume_cm3 DECIMAL(8, 2) NOT NULL,
    portion_ratio DECIMAL(4, 3) NOT NULL DEFAULT 1.000,
    effective_volume_cm3 DECIMAL(8, 2) NOT NULL,
    estimated_weight_g DECIMAL(8, 2) NOT NULL,
    calculated_kcal DECIMAL(8, 2) NOT NULL,
    protein_g DECIMAL(6, 2) NOT NULL,
    carb_g DECIMAL(6, 2) NOT NULL,
    fat_g DECIMAL(6, 2) NOT NULL,
    confidence_score DECIMAL(4, 3) DEFAULT 0.950,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_item_meal_log FOREIGN KEY (meal_log_id) REFERENCES meal_logs(id) ON DELETE CASCADE,
    INDEX idx_item_meal_log (meal_log_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
