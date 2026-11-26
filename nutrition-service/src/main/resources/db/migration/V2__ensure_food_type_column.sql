-- Ensure food_type column exists on databases initialized from legacy init-db SQL
SET @col_exists := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'food_densities'
      AND COLUMN_NAME = 'food_type'
);

SET @ddl := IF(
    @col_exists = 0,
    'ALTER TABLE food_densities ADD COLUMN food_type VARCHAR(30) DEFAULT ''COMPOSITE_DISH'' AFTER category',
    'SELECT 1'
);

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
