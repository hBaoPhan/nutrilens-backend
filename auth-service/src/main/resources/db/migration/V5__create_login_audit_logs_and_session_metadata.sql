-- ==============================================================================
-- V5: Admin Login Audit Logs & Device/IP Metadata on Refresh Tokens
-- ==============================================================================

CREATE TABLE IF NOT EXISTS login_audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NULL,
    username VARCHAR(50) NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    ip_address VARCHAR(45) NOT NULL,
    device_name VARCHAR(150) NOT NULL,
    platform VARCHAR(30) NOT NULL,
    user_agent VARCHAR(500) NULL,
    failure_reason VARCHAR(255) NULL,
    logged_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_login_audit_username_time (username, logged_at),
    INDEX idx_login_audit_event_time (event_type, logged_at),
    INDEX idx_login_audit_time (logged_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE refresh_tokens
    ADD COLUMN ip_address VARCHAR(45) NULL AFTER revoked,
    ADD COLUMN device_name VARCHAR(150) NULL AFTER ip_address,
    ADD COLUMN platform VARCHAR(30) NULL AFTER device_name;
