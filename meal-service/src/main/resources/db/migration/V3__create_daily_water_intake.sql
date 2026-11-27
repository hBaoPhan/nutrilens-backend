-- Daily water intake tracking per user and calendar date
CREATE TABLE IF NOT EXISTS daily_water_intake (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL DEFAULT 0,
    username VARCHAR(50) NOT NULL,
    log_date DATE NOT NULL,
    amount_ml INT NOT NULL DEFAULT 0,
    goal_ml INT NOT NULL DEFAULT 2300,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_water_user_date UNIQUE (username, log_date),
    INDEX idx_water_username_date (username, log_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
