-- ==============================================================================
-- V8: Clinical Allergen Ingredient Profiles (CONTAINS / HIDDEN_SAUCE / MAY_CONTAIN)
--     & Dose-Aware Clinical Metrics (GI, Sodium, Purine, Saturated Fat)
--     Single Source of Truth for AR-NutriLens Clinical Safety Engine v2
-- ==============================================================================

-- 1. Idempotently add clinical metric columns on `food_densities`
SET @has_gi := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'food_densities' AND COLUMN_NAME = 'glycemic_index'
);
SET @ddl_gi := IF(@has_gi = 0, 'ALTER TABLE food_densities ADD COLUMN glycemic_index INT NULL AFTER condition_risks', 'SELECT 1');
PREPARE s1 FROM @ddl_gi; EXECUTE s1; DEALLOCATE PREPARE s1;

SET @has_na := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'food_densities' AND COLUMN_NAME = 'sodium_mg_per_100g'
);
SET @ddl_na := IF(@has_na = 0, 'ALTER TABLE food_densities ADD COLUMN sodium_mg_per_100g DECIMAL(7,2) NULL AFTER glycemic_index', 'SELECT 1');
PREPARE s2 FROM @ddl_na; EXECUTE s2; DEALLOCATE PREPARE s2;

SET @has_purine := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'food_densities' AND COLUMN_NAME = 'purine_mg_per_100g'
);
SET @ddl_purine := IF(@has_purine = 0, 'ALTER TABLE food_densities ADD COLUMN purine_mg_per_100g DECIMAL(7,2) NULL AFTER sodium_mg_per_100g', 'SELECT 1');
PREPARE s3 FROM @ddl_purine; EXECUTE s3; DEALLOCATE PREPARE s3;

SET @has_satfat := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'food_densities' AND COLUMN_NAME = 'saturated_fat_g_per_100g'
);
SET @ddl_satfat := IF(@has_satfat = 0, 'ALTER TABLE food_densities ADD COLUMN saturated_fat_g_per_100g DECIMAL(6,2) NULL AFTER purine_mg_per_100g', 'SELECT 1');
PREPARE s4 FROM @ddl_satfat; EXECUTE s4; DEALLOCATE PREPARE s4;

-- 2. Create normalized ingredient-level allergen profile table (supports Big-9 & Vietnamese hidden sauces)
CREATE TABLE IF NOT EXISTS food_allergen_profiles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    food_code VARCHAR(50) NOT NULL,
    allergen_code VARCHAR(30) NOT NULL,
    presence_type VARCHAR(20) NOT NULL COMMENT 'CONTAINS | HIDDEN_SAUCE | MAY_CONTAIN',
    ingredient_source VARCHAR(150) NOT NULL,
    is_removable BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE KEY uq_food_allergen_presence (food_code, allergen_code, presence_type),
    INDEX idx_fap_food_code (food_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 3. Seed clinical metrics (GI, Sodium mg/100g, Purine mg/100g, Saturated Fat g/100g)
UPDATE food_densities SET glycemic_index = 73, sodium_mg_per_100g = 5.00,   purine_mg_per_100g = 18.00,  saturated_fat_g_per_100g = 0.10 WHERE food_code = 'RICE_WHITE';
UPDATE food_densities SET glycemic_index = 85, sodium_mg_per_100g = 190.00, purine_mg_per_100g = 28.00,  saturated_fat_g_per_100g = 1.60 WHERE food_code IN ('XOI', 'XOI_XEO');
UPDATE food_densities SET glycemic_index = 78, sodium_mg_per_100g = 380.00, purine_mg_per_100g = 45.00,  saturated_fat_g_per_100g = 3.20 WHERE food_code = 'COM_RANG';
UPDATE food_densities SET glycemic_index = 72, sodium_mg_per_100g = 340.00, purine_mg_per_100g = 62.00,  saturated_fat_g_per_100g = 3.40 WHERE food_code = 'COM_TAM';
UPDATE food_densities SET glycemic_index = 75, sodium_mg_per_100g = 460.00, purine_mg_per_100g = 42.00,  saturated_fat_g_per_100g = 2.60 WHERE food_code = 'BANH_MI';
UPDATE food_densities SET glycemic_index = 58, sodium_mg_per_100g = 420.00, purine_mg_per_100g = 78.00,  saturated_fat_g_per_100g = 1.90 WHERE food_code = 'PHO_BO';
UPDATE food_densities SET glycemic_index = 56, sodium_mg_per_100g = 480.00, purine_mg_per_100g = 92.00,  saturated_fat_g_per_100g = 2.40 WHERE food_code = 'BUN_BO_HUE';
UPDATE food_densities SET glycemic_index = 55, sodium_mg_per_100g = 680.00, purine_mg_per_100g = 86.00,  saturated_fat_g_per_100g = 3.10 WHERE food_code = 'BUN_DAU_MAM_TOM';
UPDATE food_densities SET glycemic_index = 54, sodium_mg_per_100g = 360.00, purine_mg_per_100g = 68.00,  saturated_fat_g_per_100g = 2.80 WHERE food_code IN ('BUN_CHA_HA_NOI', 'BUN_THIT_NUONG');
UPDATE food_densities SET glycemic_index = 50, sodium_mg_per_100g = 240.00, purine_mg_per_100g = 72.00,  saturated_fat_g_per_100g = 0.80 WHERE food_code = 'GOI_CUON';
UPDATE food_densities SET glycemic_index = 68, sodium_mg_per_100g = 390.00, purine_mg_per_100g = 240.00, saturated_fat_g_per_100g = 4.60 WHERE food_code = 'CHAO_LONG';
UPDATE food_densities SET glycemic_index = 0,  sodium_mg_per_100g = 110.00, purine_mg_per_100g = 147.00, saturated_fat_g_per_100g = 0.30 WHERE food_code = 'SHRIMP_BOILED';
UPDATE food_densities SET glycemic_index = 0,  sodium_mg_per_100g = 124.00, purine_mg_per_100g = 5.00,   saturated_fat_g_per_100g = 3.10 WHERE food_code = 'BOILED_EGG';
UPDATE food_densities SET glycemic_index = 0,  sodium_mg_per_100g = 74.00,  purine_mg_per_100g = 110.00, saturated_fat_g_per_100g = 1.00 WHERE food_code = 'CHICKEN_BREAST';
UPDATE food_densities SET glycemic_index = 0,  sodium_mg_per_100g = 60.00,  purine_mg_per_100g = 170.00, saturated_fat_g_per_100g = 2.50 WHERE food_code IN ('SALMON_FILLET', 'SALMON_STEAK');
UPDATE food_densities SET glycemic_index = 0,  sodium_mg_per_100g = 65.00,  purine_mg_per_100g = 118.00, saturated_fat_g_per_100g = 4.20 WHERE food_code = 'BEEF_LEAN';
UPDATE food_densities SET glycemic_index = 0,  sodium_mg_per_100g = 290.00, purine_mg_per_100g = 115.00, saturated_fat_g_per_100g = 5.20 WHERE food_code = 'PORK_GRILLED';
UPDATE food_densities SET glycemic_index = 15, sodium_mg_per_100g = 12.00,  purine_mg_per_100g = 68.00,  saturated_fat_g_per_100g = 0.70 WHERE food_code = 'TOFU_STEAMED';
UPDATE food_densities SET glycemic_index = 35, sodium_mg_per_100g = 46.00,  purine_mg_per_100g = 5.00,   saturated_fat_g_per_100g = 2.10 WHERE food_code = 'SUA_CHUA';
UPDATE food_densities SET glycemic_index = 54, sodium_mg_per_100g = 36.00,  purine_mg_per_100g = 12.00,  saturated_fat_g_per_100g = 0.05 WHERE food_code = 'SWEET_POTATO';
UPDATE food_densities SET glycemic_index = 15, sodium_mg_per_100g = 33.00,  purine_mg_per_100g = 42.00,  saturated_fat_g_per_100g = 0.05 WHERE food_code IN ('BROCCOLI', 'SALAD_GREENS', 'CUCUMBER', 'CHERRY_TOMATO', 'MUSHROOM');
UPDATE food_densities SET glycemic_index = 55, sodium_mg_per_100g = 8.00,   purine_mg_per_100g = 32.00,  saturated_fat_g_per_100g = 0.30 WHERE food_code = 'OATMEAL_BOWL';
UPDATE food_densities SET glycemic_index = 15, sodium_mg_per_100g = 7.00,   purine_mg_per_100g = 19.00,  saturated_fat_g_per_100g = 2.10 WHERE food_code = 'AVOCADO';
UPDATE food_densities SET glycemic_index = 58, sodium_mg_per_100g = 450.00, purine_mg_per_100g = 105.00, saturated_fat_g_per_100g = 1.40 WHERE food_code = 'BANH_CANH';
UPDATE food_densities SET glycemic_index = 82, sodium_mg_per_100g = 280.00, purine_mg_per_100g = 48.00,  saturated_fat_g_per_100g = 2.50 WHERE food_code = 'BANH_CHUNG';
UPDATE food_densities SET glycemic_index = 68, sodium_mg_per_100g = 310.00, purine_mg_per_100g = 78.00,  saturated_fat_g_per_100g = 3.80 WHERE food_code IN ('BANH_KHOT', 'BANH_XEO');
UPDATE food_densities SET glycemic_index = 70, sodium_mg_per_100g = 560.00, purine_mg_per_100g = 62.00,  saturated_fat_g_per_100g = 2.40 WHERE food_code = 'BANH_TRANG_TRON';
UPDATE food_densities SET glycemic_index = 48, sodium_mg_per_100g = 410.00, purine_mg_per_100g = 96.00,  saturated_fat_g_per_100g = 3.20 WHERE food_code = 'BO_KHO';
UPDATE food_densities SET glycemic_index = 25, sodium_mg_per_100g = 340.00, purine_mg_per_100g = 105.00, saturated_fat_g_per_100g = 5.40 WHERE food_code = 'BO_LA_LOT';
UPDATE food_densities SET glycemic_index = 54, sodium_mg_per_100g = 620.00, purine_mg_per_100g = 128.00, saturated_fat_g_per_100g = 1.60 WHERE food_code = 'BUN_MAM';
UPDATE food_densities SET glycemic_index = 54, sodium_mg_per_100g = 470.00, purine_mg_per_100g = 112.00, saturated_fat_g_per_100g = 1.40 WHERE food_code = 'BUN_RIEU';
UPDATE food_densities SET glycemic_index = 30, sodium_mg_per_100g = 340.00, purine_mg_per_100g = 88.00,  saturated_fat_g_per_100g = 0.50 WHERE food_code = 'CANH_CHUA';
UPDATE food_densities SET glycemic_index = 62, sodium_mg_per_100g = 380.00, purine_mg_per_100g = 68.00,  saturated_fat_g_per_100g = 5.20 WHERE food_code = 'CHA_GIO';
UPDATE food_densities SET glycemic_index = 0,  sodium_mg_per_100g = 520.00, purine_mg_per_100g = 122.00, saturated_fat_g_per_100g = 9.50 WHERE food_code = 'HEO_QUAY';
UPDATE food_densities SET glycemic_index = 56, sodium_mg_per_100g = 440.00, purine_mg_per_100g = 92.00,  saturated_fat_g_per_100g = 1.20 WHERE food_code = 'HU_TIEU';
UPDATE food_densities SET glycemic_index = 42, sodium_mg_per_100g = 510.00, purine_mg_per_100g = 135.00, saturated_fat_g_per_100g = 2.00 WHERE food_code = 'LAU';
UPDATE food_densities SET glycemic_index = 68, sodium_mg_per_100g = 460.00, purine_mg_per_100g = 54.00,  saturated_fat_g_per_100g = 2.60 WHERE food_code = 'MI_XAO';
UPDATE food_densities SET glycemic_index = 20, sodium_mg_per_100g = 580.00, purine_mg_per_100g = 86.00,  saturated_fat_g_per_100g = 6.80 WHERE food_code = 'THIT_KHO';
UPDATE food_densities SET glycemic_index = 64, sodium_mg_per_100g = 320.00, purine_mg_per_100g = 64.00,  saturated_fat_g_per_100g = 0.90 WHERE food_code = 'BANH_BEO';
UPDATE food_densities SET glycemic_index = 54, sodium_mg_per_100g = 460.00, purine_mg_per_100g = 104.00, saturated_fat_g_per_100g = 1.10 WHERE food_code = 'BUN_CHA_CA';
UPDATE food_densities SET glycemic_index = 60, sodium_mg_per_100g = 450.00, purine_mg_per_100g = 94.00,  saturated_fat_g_per_100g = 1.70 WHERE food_code = 'MI_QUANG';
UPDATE food_densities SET glycemic_index = 72, sodium_mg_per_100g = 2.00,   purine_mg_per_100g = 8.00,   saturated_fat_g_per_100g = 0.02 WHERE food_code IN ('WATERMELON', 'DUA_HAU');

-- 4. Seed granular Vietnamese ingredient-level allergen profiles (CONTAINS / HIDDEN_SAUCE / MAY_CONTAIN)
INSERT INTO food_allergen_profiles (food_code, allergen_code, presence_type, ingredient_source, is_removable) VALUES
-- Crustacean / Fish / Mollusk (all also match parent SEAFOOD)
('SHRIMP_BOILED',   'CRUSTACEAN', 'CONTAINS',     'Tôm luộc nguyên con',                                        FALSE),
('GOI_CUON',        'CRUSTACEAN', 'CONTAINS',     'Tôm luộc trong nhân cuốn',                                   FALSE),
('GOI_CUON',        'PEANUT',     'MAY_CONTAIN',  'Tương chấm bơ đậu phộng / đậu phộng giã rắc kèm',            TRUE),
('BUN_BO_HUE',      'CRUSTACEAN', 'HIDDEN_SAUCE', 'Mắm ruốc Huế nêm trong nước dùng & chả cua',                 FALSE),
('BUN_DAU_MAM_TOM', 'CRUSTACEAN', 'HIDDEN_SAUCE', 'Mắm tôm chấm kèm (lên men từ ruốc/tôm)',                     TRUE),
('BUN_DAU_MAM_TOM', 'SOY',        'CONTAINS',     'Đậu phụ rán từ đậu nành',                                    FALSE),
('BUN_THIT_NUONG',  'PEANUT',     'MAY_CONTAIN',  'Đậu phộng rang rắc mặt tô',                                  TRUE),
('BUN_THIT_NUONG',  'FISH',       'HIDDEN_SAUCE', 'Nước mắm chua ngọt chan kèm',                                TRUE),
('BOILED_EGG',      'EGG',        'CONTAINS',     'Trứng gà/vịt nguyên quả',                                    FALSE),
('COM_TAM',         'EGG',        'MAY_CONTAIN',  'Trứng ốp la / chả trứng hấp kèm sườn',                       TRUE),
('COM_TAM',         'FISH',       'HIDDEN_SAUCE', 'Nước mắm kẹo chan cơm tấm',                                  TRUE),
('COM_RANG',        'EGG',        'CONTAINS',     'Trứng chiên đảo đều trong cơm rang',                         FALSE),
('BANH_MI',         'GLUTEN',     'CONTAINS',     'Vỏ bánh mì làm từ bột lúa mì',                               FALSE),
('BANH_MI',         'EGG',        'MAY_CONTAIN',  'Sốt bơ trứng mayonnaise / trứng ốp la bên trong',            TRUE),
('BANH_MI',         'DAIRY',      'MAY_CONTAIN',  'Bơ sữa phết ruột bánh mì',                                   TRUE),
('SUA_CHUA',        'DAIRY',      'CONTAINS',     'Sữa bò lên men chứa Lactose & Casein',                       FALSE),
('TOFU_STEAMED',    'SOY',        'CONTAINS',     'Đậu phụ làm từ hạt đậu nành',                                FALSE),
('SALMON_FILLET',   'FISH',       'CONTAINS',     'Phi lê cá hồi tươi',                                         FALSE),
('BANH_CANH',       'CRUSTACEAN', 'CONTAINS',     'Thịt cua / tôm và nước dùng hải sản',                        FALSE),
('BANH_KHOT',       'CRUSTACEAN', 'CONTAINS',     'Tôm tươi trong nhân bánh khọt',                              FALSE),
('BANH_XEO',        'CRUSTACEAN', 'CONTAINS',     'Tôm nhân bánh xèo',                                          FALSE),
('BANH_XEO',        'FISH',       'HIDDEN_SAUCE', 'Nước mắm tỏi ớt chấm kèm',                                   TRUE),
('BANH_TRANG_TRON', 'PEANUT',     'MAY_CONTAIN',  'Đậu phộng rang trộn cùng bánh tráng',                        TRUE),
('BANH_TRANG_TRON', 'EGG',        'MAY_CONTAIN',  'Trứng cút luộc trộn kèm',                                    TRUE),
('BANH_TRANG_TRON', 'CRUSTACEAN', 'HIDDEN_SAUCE', 'Tép khô / muối tôm Tây Ninh',                                FALSE),
('BO_LA_LOT',       'PEANUT',     'MAY_CONTAIN',  'Đậu phộng rang rắc mặt & mắm nêm chấm kèm',                  TRUE),
('BUN_MAM',         'FISH',       'HIDDEN_SAUCE', 'Nước lèo nấu từ mắm cá linh / cá sặc',                       FALSE),
('BUN_MAM',         'CRUSTACEAN', 'CONTAINS',     'Tôm tươi ăn kèm trong tô bún mắm',                           FALSE),
('BUN_MAM',         'MOLLUSK',    'CONTAINS',     'Mực tươi trong topping hải sản',                             FALSE),
('BUN_RIEU',        'CRUSTACEAN', 'CONTAINS',     'Riêu cua đồng & mắm tôm nêm nước lèo',                       FALSE),
('BUN_RIEU',        'SOY',        'CONTAINS',     'Đậu hũ chiên trong tô bún riêu',                             FALSE),
('CANH_CHUA',       'FISH',       'CONTAINS',     'Thịt cá nấu canh chua & nước mắm nêm',                       FALSE),
('CHA_GIO',         'EGG',        'CONTAINS',     'Trứng trộn kết dính nhân chả giò',                           FALSE),
('CHA_GIO',         'CRUSTACEAN', 'MAY_CONTAIN',  'Tôm/cua băm trong nhân nem rán',                             FALSE),
('HU_TIEU',         'CRUSTACEAN', 'CONTAINS',     'Tôm luộc & khô mực hầm nước dùng',                           FALSE),
('HU_TIEU',         'EGG',        'MAY_CONTAIN',  'Trứng cút trong tô hủ tiếu Nam Vang',                        TRUE),
('LAU',             'CRUSTACEAN', 'CONTAINS',     'Tôm/cua nhúng lẩu & nước dùng hải sản',                      FALSE),
('LAU',             'MOLLUSK',    'CONTAINS',     'Mực/nghêu trong set lẩu hải sản',                            FALSE),
('MI_XAO',          'GLUTEN',     'CONTAINS',     'Sợi mì làm từ bột lúa mì',                                   FALSE),
('MI_XAO',          'EGG',        'CONTAINS',     'Mì trứng & trứng xào kèm',                                   FALSE),
('MI_XAO',          'SOY',        'HIDDEN_SAUCE', 'Nước tương (xì dầu) nêm khi xào',                            FALSE),
('THIT_KHO',        'EGG',        'MAY_CONTAIN',  'Trứng vịt/trứng cút kho cùng thịt',                          TRUE),
('THIT_KHO',        'FISH',       'HIDDEN_SAUCE', 'Nước mắm kho thịt tàu',                                      FALSE),
('BANH_BEO',        'CRUSTACEAN', 'CONTAINS',     'Tôm cháy rắc mặt chén bánh bèo',                             FALSE),
('BUN_CHA_CA',      'FISH',       'CONTAINS',     'Chả cá biển & nước dùng xương cá',                           FALSE),
('MI_QUANG',        'CRUSTACEAN', 'CONTAINS',     'Tôm rim trong nhân mì Quảng',                                FALSE),
('MI_QUANG',        'PEANUT',     'MAY_CONTAIN',  'Đậu phộng rang rắc trên tô mì Quảng',                        TRUE),
('MI_QUANG',        'EGG',        'MAY_CONTAIN',  'Trứng cút ăn kèm mì Quảng',                                  TRUE),
('MI_QUANG',        'SESAME',     'MAY_CONTAIN',  'Bánh tráng mè nướng bẻ ăn kèm',                              TRUE)
ON DUPLICATE KEY UPDATE
    ingredient_source = VALUES(ingredient_source),
    is_removable = VALUES(is_removable);
