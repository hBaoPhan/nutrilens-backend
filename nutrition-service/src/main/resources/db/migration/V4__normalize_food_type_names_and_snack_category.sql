-- ==============================================================================
-- V4: Normalize food_densities metadata
--   1. Trim leading/trailing whitespace in display_name
--   2. Populate food_type (COMPOSITE_DISH vs ATOMIC_INGREDIENT) for all items
--   3. Move fresh fruits and yogurt from Breakfast to Snack category
-- ==============================================================================

-- 1. Trim trailing/leading whitespace in display_name
UPDATE food_densities
SET display_name = TRIM(display_name)
WHERE display_name <> TRIM(display_name);

-- 2a. Mark prepared multi-component Vietnamese dishes as COMPOSITE_DISH
UPDATE food_densities
SET food_type = 'COMPOSITE_DISH'
WHERE food_code IN (
    'BANH_CUON',
    'BANH_GIO',
    'BANH_MI',
    'BUN_BO_HUE',
    'BUN_CHA_HA_NOI',
    'BUN_DAU_MAM_TOM',
    'BUN_THIT_NUONG',
    'CHAO_LONG',
    'COM_DEP',
    'COM_TAM',
    'COM_RANG',
    'PHO_BO',
    'GOI_CUON',
    'XOI'
);

-- 2b. Mark single foods, proteins, vegetables, fruits, and dairy as ATOMIC_INGREDIENT
UPDATE food_densities
SET food_type = 'ATOMIC_INGREDIENT'
WHERE food_code IN (
    'BOILED_EGG',
    'CARROT',
    'CHICKEN_BREAST',
    'BROCCOLI',
    'CUCUMBER',
    'SWEET_POTATO',
    'TOFU_STEAMED',
    'SHRIMP_BOILED',
    'RICE_WHITE',
    'PORK_GRILLED',
    'ORANGE',
    'BANANA',
    'APPLE',
    'COCONUT',
    'SUA_CHUA',
    'WATERMELON'
);

-- 2c. Defensive fallback for any custom rows with blank/null food_type
UPDATE food_densities
SET food_type = 'COMPOSITE_DISH'
WHERE food_type IS NULL OR TRIM(food_type) = '';

-- 3. Move fruits and yogurt to Snack category so afternoon/evening snack recommendations match
UPDATE food_densities
SET category = 'Snack'
WHERE food_code IN (
    'ORANGE',
    'BANANA',
    'APPLE',
    'COCONUT',
    'SUA_CHUA',
    'WATERMELON'
);
