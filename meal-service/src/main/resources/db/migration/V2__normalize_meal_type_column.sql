-- Normalize legacy ENUM meal_type column to VARCHAR(20) matching JPA entity validation
ALTER TABLE meal_logs MODIFY COLUMN meal_type VARCHAR(20) NOT NULL;
