-- Support external AI-recognized dishes (Gemini Vision fallback) cleanly without polluting food_densities
ALTER TABLE meal_items
    MODIFY COLUMN food_density_id BIGINT NULL,
    ADD COLUMN recognition_source VARCHAR(32) NOT NULL DEFAULT 'YOLO_CATALOG',
    ADD COLUMN is_ai_estimated TINYINT(1) NOT NULL DEFAULT 0;

CREATE INDEX idx_meal_items_recognition_source ON meal_items (recognition_source);
