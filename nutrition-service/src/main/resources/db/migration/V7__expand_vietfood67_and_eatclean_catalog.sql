-- ==============================================================================
-- V7: Expand NutriLens Food Catalog from 30 -> 58 Classes (VietFood67 + Eat Clean)
--     and add DB-driven clinical safety metadata (`allergen_tags`, `condition_risks`)
--     so newly added / Admin Discovery Flywheel foods filter allergens automatically.
-- ==============================================================================

-- 1. Idempotently add `allergen_tags` column if missing
SET @has_allergen_tags := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'food_densities'
      AND COLUMN_NAME = 'allergen_tags'
);
SET @ddl_allergen := IF(
    @has_allergen_tags = 0,
    'ALTER TABLE food_densities ADD COLUMN allergen_tags VARCHAR(150) NULL AFTER icon_color',
    'SELECT 1'
);
PREPARE stmt_allergen FROM @ddl_allergen;
EXECUTE stmt_allergen;
DEALLOCATE PREPARE stmt_allergen;

-- 2. Idempotently add `condition_risks` column if missing
SET @has_condition_risks := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'food_densities'
      AND COLUMN_NAME = 'condition_risks'
);
SET @ddl_condition := IF(
    @has_condition_risks = 0,
    'ALTER TABLE food_densities ADD COLUMN condition_risks VARCHAR(150) NULL AFTER allergen_tags',
    'SELECT 1'
);
PREPARE stmt_condition FROM @ddl_condition;
EXECUTE stmt_condition;
DEALLOCATE PREPARE stmt_condition;

-- 3. Insert 28 new canonical classes (20 VietFood67 Composite + 8 Eat Clean Atomic)
--    Synchronized 1:1 with ai-service/scripts/vision_pipeline/class_manifest.json
INSERT INTO food_densities (
    category_id, food_code, display_name, category, food_type,
    density_g_per_cm3, kcal_per_100g, protein_per_100g, carb_per_100g, fat_per_100g,
    serving_weight_g, serving_volume_cm3, emoji, icon_type, icon_bg_color, icon_color,
    allergen_tags, condition_risks, is_highlighted_more, is_active
) VALUES
-- 20 NEW VIETNAMESE COMPOSITE DISHES (VietFood67)
(2, 'BANH_CANH', 'Bánh Canh Cua / Giò Heo', 'Lunch', 'COMPOSITE_DISH', 1.0300, 118.00, 6.50, 15.80, 3.20, 440.00, 427.00, '🍜', 'noodle', '#FFEFE6', '#EA580C', 'SEAFOOD', 'HYPERTENSION,GOUT', 0, 1),
(1, 'BANH_CHUNG', 'Bánh Chưng / Bánh Tét Nhân Đậu Thịt', 'Breakfast', 'COMPOSITE_DISH', 1.1800, 220.00, 6.20, 36.00, 5.80, 200.00, 170.00, '🟩', 'rice', '#ECFDF5', '#059669', NULL, 'DIABETES,DYSLIPIDEMIA', 0, 1),
(1, 'BANH_KHOT', 'Bánh Khọt Tôm Giòn', 'Snack', 'COMPOSITE_DISH', 0.8800, 215.00, 7.50, 24.00, 9.80, 200.00, 227.00, '🥞', 'roll', '#FFF7ED', '#D97706', 'SEAFOOD', 'DYSLIPIDEMIA', 0, 1),
(1, 'BANH_TRANG_TRON', 'Bánh Tráng Trộn Sài Gòn', 'Snack', 'COMPOSITE_DISH', 0.7200, 245.00, 7.20, 34.00, 8.90, 180.00, 250.00, '🥗', 'salad', '#FEF2F2', '#DC2626', 'PEANUT,EGG,SEAFOOD', 'HYPERTENSION,GASTRITIS', 0, 1),
(1, 'BANH_XEO', 'Bánh Xèo Tôm Thịt Giá Đỗ', 'Dinner', 'COMPOSITE_DISH', 0.7800, 210.00, 8.00, 22.50, 9.60, 250.00, 320.00, '🌮', 'roll', '#FEF9C3', '#CA8A04', 'SEAFOOD', 'DYSLIPIDEMIA', 1, 1),
(3, 'BO_KHO', 'Bò Kho Cà Rốt Hầm Mềm', 'Dinner', 'COMPOSITE_DISH', 1.0400, 132.00, 10.20, 8.50, 6.40, 380.00, 365.00, '🍲', 'soup', '#FFEBE6', '#B91C1C', NULL, 'HYPERTENSION,DYSLIPIDEMIA', 0, 1),
(3, 'BO_LA_LOT', 'Bò Cuốn Lá Lốt Nướng', 'Dinner', 'COMPOSITE_DISH', 0.9800, 205.00, 16.50, 5.20, 13.00, 180.00, 184.00, '🍢', 'meat', '#ECFDF5', '#15803D', 'PEANUT', 'DYSLIPIDEMIA', 0, 1),
(2, 'BUN_MAM', 'Bún Mắm Miền Tây Hải Sản', 'Lunch', 'COMPOSITE_DISH', 1.0200, 124.00, 8.20, 14.00, 3.90, 450.00, 441.00, '🍜', 'noodle', '#FEF2F2', '#991B1B', 'SEAFOOD', 'HYPERTENSION,GOUT', 0, 1),
(2, 'BUN_RIEU', 'Bún Riêu Cua Đậu Hũ Cà Chua', 'Lunch', 'COMPOSITE_DISH', 1.0200, 112.00, 6.90, 14.20, 3.10, 450.00, 441.00, '🍜', 'noodle', '#FFEFE6', '#E11D48', 'SEAFOOD,SOY', 'HYPERTENSION,GOUT', 1, 1),
(2, 'CANH_CHUA', 'Canh Chua Cá / Canh Rau Việt', 'Dinner', 'COMPOSITE_DISH', 1.0100, 62.00, 5.20, 6.50, 1.60, 350.00, 346.00, '🥣', 'soup', '#EBF5FF', '#0284C7', 'SEAFOOD', 'GASTRITIS', 0, 1),
(3, 'CHA_GIO', 'Chả Giò / Nem Rán Giòn', 'Lunch', 'COMPOSITE_DISH', 0.8800, 268.00, 9.80, 24.50, 14.50, 150.00, 170.00, '🌯', 'roll', '#FFF4E0', '#B45309', 'EGG,SEAFOOD', 'DYSLIPIDEMIA', 0, 1),
(3, 'HEO_QUAY', 'Thịt Heo Quay Giòn Bì', 'Lunch', 'COMPOSITE_DISH', 1.0400, 310.00, 21.00, 1.50, 24.50, 150.00, 144.00, '🥩', 'meat', '#FEE2E2', '#991B1B', NULL, 'DYSLIPIDEMIA,GOUT,HYPERTENSION', 0, 1),
(2, 'HU_TIEU', 'Hủ Tiếu Nam Vang Tôm Thịt', 'Breakfast', 'COMPOSITE_DISH', 1.0200, 110.00, 6.80, 14.80, 2.60, 430.00, 422.00, '🍜', 'noodle', '#EBF5FF', '#2563EB', 'SEAFOOD,EGG', 'HYPERTENSION', 1, 1),
(2, 'KHO_QUA_THIT', 'Canh Khổ Qua Nhồi Thịt', 'Dinner', 'COMPOSITE_DISH', 1.0100, 78.00, 6.40, 4.20, 3.80, 320.00, 317.00, '🥣', 'soup', '#ECFDF5', '#16A34A', NULL, NULL, 0, 1),
(2, 'LAU', 'Lẩu Thái / Lẩu Hải Sản Thập Cẩm', 'Dinner', 'COMPOSITE_DISH', 1.0200, 108.00, 8.50, 7.50, 4.80, 600.00, 588.00, '🍲', 'soup', '#FFEBE6', '#DC2626', 'SEAFOOD', 'HYPERTENSION,GOUT,GASTRITIS', 0, 1),
(2, 'MI_XAO', 'Mì Trứng / Mì Xào Thịt Rau', 'Lunch', 'COMPOSITE_DISH', 0.9200, 182.00, 7.40, 24.50, 6.20, 320.00, 348.00, '🍝', 'noodle', '#FFF7ED', '#EA580C', 'EGG', 'DIABETES,DYSLIPIDEMIA', 0, 1),
(3, 'THIT_KHO', 'Thịt Kho Tàu / Thịt Kho Trứng', 'Dinner', 'COMPOSITE_DISH', 1.0500, 238.00, 14.50, 5.20, 17.80, 200.00, 190.00, '🍲', 'meat', '#FFF4E0', '#92400E', 'EGG', 'DYSLIPIDEMIA,HYPERTENSION', 0, 1),
(1, 'BANH_BEO', 'Bánh Bèo Chén Tôm Chấy', 'Snack', 'COMPOSITE_DISH', 0.9600, 148.00, 5.80, 24.00, 3.20, 180.00, 188.00, '🥟', 'roll', '#F8FAFC', '#475569', 'SEAFOOD', NULL, 0, 1),
(2, 'BUN_CHA_CA', 'Bún Chả Cá Nha Trang / Đà Nẵng', 'Breakfast', 'COMPOSITE_DISH', 1.0200, 114.00, 7.60, 14.50, 2.80, 430.00, 422.00, '🍜', 'noodle', '#EBF5FF', '#0369A1', 'SEAFOOD', 'HYPERTENSION', 0, 1),
(2, 'MI_QUANG', 'Mì Quảng Tôm Thịt Bánh Tráng', 'Lunch', 'COMPOSITE_DISH', 0.9800, 135.00, 8.40, 16.20, 4.10, 400.00, 408.00, '🍜', 'noodle', '#FEF9C3', '#B45309', 'SEAFOOD,PEANUT,EGG', 'HYPERTENSION', 1, 1),

-- 8 NEW CORE EAT CLEAN ATOMIC INGREDIENTS
(5, 'AVOCADO', 'Bơ Sáp Tươi Eat Clean', 'Breakfast', 'ATOMIC_INGREDIENT', 0.9600, 160.00, 2.00, 8.50, 14.70, 100.00, 104.00, '🥑', 'vegetable', '#ECFDF5', '#15803D', NULL, NULL, 1, 1),
(5, 'SALMON_FILLET', 'Cá Hồi Áp Chảo / Cá Nạc', 'Dinner', 'ATOMIC_INGREDIENT', 1.0300, 208.00, 20.40, 0.00, 13.40, 150.00, 146.00, '🐟', 'seafood', '#FFEFE6', '#EA580C', 'SEAFOOD', 'GOUT', 1, 1),
(3, 'BEEF_LEAN', 'Thịt Bò Áp Chảo / Bít Tết Nạc', 'Dinner', 'ATOMIC_INGREDIENT', 1.0600, 215.00, 26.50, 0.00, 11.20, 150.00, 142.00, '🥩', 'meat', '#FEE2E2', '#B91C1C', NULL, 'GOUT', 1, 1),
(4, 'SALAD_GREENS', 'Rau Xà Lách / Salad Xanh', 'Lunch', 'ATOMIC_INGREDIENT', 0.3500, 18.00, 1.40, 3.30, 0.20, 100.00, 286.00, '🥬', 'salad', '#E8F8ED', '#16A34A', NULL, NULL, 1, 1),
(4, 'CHERRY_TOMATO', 'Cà Chua Bi / Cà Chua Tươi', 'Lunch', 'ATOMIC_INGREDIENT', 0.9500, 18.00, 0.90, 3.90, 0.20, 100.00, 105.00, '🍅', 'vegetable', '#FEF2F2', '#DC2626', NULL, NULL, 0, 1),
(1, 'CORN_BOILED', 'Bắp Mỹ / Ngô Luộc Eat Clean', 'Breakfast', 'ATOMIC_INGREDIENT', 0.8200, 96.00, 3.40, 21.00, 1.50, 120.00, 146.00, '🌽', 'vegetable', '#FEF9C3', '#CA8A04', NULL, NULL, 0, 1),
(4, 'MUSHROOM', 'Nấm Áp Chảo / Nấm Hấp', 'Dinner', 'ATOMIC_INGREDIENT', 0.6500, 28.00, 3.10, 4.30, 0.30, 100.00, 154.00, '🍄', 'vegetable', '#F5F5F4', '#57534E', NULL, NULL, 0, 1),
(5, 'OATMEAL_BOWL', 'Yến Mạch Eat Clean (Oatmeal)', 'Breakfast', 'ATOMIC_INGREDIENT', 0.9800, 72.00, 2.50, 12.20, 1.50, 250.00, 255.00, '🥣', 'rice', '#FFF7ED', '#B45309', NULL, NULL, 1, 1)
ON DUPLICATE KEY UPDATE
    display_name = VALUES(display_name),
    category = VALUES(category),
    food_type = VALUES(food_type),
    density_g_per_cm3 = VALUES(density_g_per_cm3),
    kcal_per_100g = VALUES(kcal_per_100g),
    protein_per_100g = VALUES(protein_per_100g),
    carb_per_100g = VALUES(carb_per_100g),
    fat_per_100g = VALUES(fat_per_100g),
    serving_weight_g = VALUES(serving_weight_g),
    serving_volume_cm3 = VALUES(serving_volume_cm3),
    emoji = VALUES(emoji),
    icon_type = VALUES(icon_type),
    icon_bg_color = VALUES(icon_bg_color),
    icon_color = VALUES(icon_color),
    allergen_tags = VALUES(allergen_tags),
    condition_risks = VALUES(condition_risks),
    is_highlighted_more = VALUES(is_highlighted_more),
    is_active = 1;

-- 4. Backfill clinical safety metadata on the original 30 canonical foods
UPDATE food_densities SET allergen_tags = 'EGG,DAIRY', condition_risks = 'DIABETES' WHERE food_code = 'BANH_MI';
UPDATE food_densities SET allergen_tags = 'SEAFOOD', condition_risks = 'HYPERTENSION,GASTRITIS' WHERE food_code = 'BUN_BO_HUE';
UPDATE food_densities SET allergen_tags = 'SEAFOOD,SOY', condition_risks = 'HYPERTENSION' WHERE food_code = 'BUN_DAU_MAM_TOM';
UPDATE food_densities SET allergen_tags = 'PEANUT', condition_risks = NULL WHERE food_code = 'BUN_THIT_NUONG';
UPDATE food_densities SET allergen_tags = NULL, condition_risks = 'GOUT,DYSLIPIDEMIA' WHERE food_code = 'CHAO_LONG';
UPDATE food_densities SET allergen_tags = NULL, condition_risks = 'DIABETES' WHERE food_code IN ('COM_DEP', 'XOI', 'RICE_WHITE');
UPDATE food_densities SET allergen_tags = 'EGG', condition_risks = 'DYSLIPIDEMIA' WHERE food_code = 'COM_TAM';
UPDATE food_densities SET allergen_tags = 'EGG', condition_risks = 'DIABETES,DYSLIPIDEMIA' WHERE food_code = 'COM_RANG';
UPDATE food_densities SET allergen_tags = NULL, condition_risks = 'HYPERTENSION' WHERE food_code = 'PHO_BO';
UPDATE food_densities SET allergen_tags = 'SEAFOOD,PEANUT', condition_risks = 'GOUT' WHERE food_code = 'GOI_CUON';
UPDATE food_densities SET allergen_tags = 'EGG', condition_risks = NULL WHERE food_code = 'BOILED_EGG';
UPDATE food_densities SET allergen_tags = 'SOY', condition_risks = NULL WHERE food_code = 'TOFU_STEAMED';
UPDATE food_densities SET allergen_tags = 'SEAFOOD', condition_risks = 'GOUT' WHERE food_code = 'SHRIMP_BOILED';
UPDATE food_densities SET allergen_tags = NULL, condition_risks = 'DYSLIPIDEMIA' WHERE food_code = 'PORK_GRILLED';
UPDATE food_densities SET allergen_tags = 'DAIRY', condition_risks = NULL WHERE food_code = 'SUA_CHUA';
