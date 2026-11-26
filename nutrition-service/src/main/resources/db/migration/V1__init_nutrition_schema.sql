CREATE TABLE IF NOT EXISTS food_densities (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    category_id INT NULL DEFAULT 1,
    food_code VARCHAR(50) NOT NULL UNIQUE,
    display_name VARCHAR(150) NOT NULL,
    category VARCHAR(50) DEFAULT 'Breakfast',
    food_type VARCHAR(30) DEFAULT 'COMPOSITE_DISH',
    density_g_per_cm3 DECIMAL(6, 4) NOT NULL,
    kcal_per_100g DECIMAL(6, 2) NOT NULL,
    protein_per_100g DECIMAL(6, 2) NOT NULL,
    carb_per_100g DECIMAL(6, 2) NOT NULL,
    fat_per_100g DECIMAL(6, 2) NOT NULL,
    serving_weight_g DECIMAL(6, 2) DEFAULT 100.00,
    serving_volume_cm3 DECIMAL(6, 2) DEFAULT 150.00,
    emoji VARCHAR(20) DEFAULT NULL,
    icon_type VARCHAR(50) DEFAULT 'salad',
    icon_bg_color VARCHAR(20) DEFAULT '#FFEFE6',
    icon_color VARCHAR(20) DEFAULT '#F37340',
    is_highlighted_more BOOLEAN DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_food_code (food_code),
    INDEX idx_food_category (category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS nutrition_tips (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(150) NOT NULL,
    content VARCHAR(500) NOT NULL,
    category VARCHAR(50) NOT NULL DEFAULT 'GENERAL',
    icon_type VARCHAR(50) NOT NULL DEFAULT 'salad',
    target_goal VARCHAR(50) NOT NULL DEFAULT 'ALL',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_tips_active (is_active),
    INDEX idx_tips_target (target_goal)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
