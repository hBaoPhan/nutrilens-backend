-- ==============================================================================
-- V3: Standardize food icon_type, icon_bg_color, icon_color, and emoji
-- Ensures every canonical food item has a distinct, semantically accurate icon
-- synchronized across MySQL, nutrition-service, meal-service, Unity, and Web Portal.
-- ==============================================================================

-- Tier 1: 14 Vietnamese Composite Dishes
UPDATE food_densities SET emoji = '🥞', icon_type = 'roll',   icon_bg_color = '#FFEFE6', icon_color = '#E86A33' WHERE food_code = 'BANH_CUON';
UPDATE food_densities SET emoji = '🥟', icon_type = 'roll',   icon_bg_color = '#E8F8ED', icon_color = '#27AE60' WHERE food_code = 'BANH_GIO';
UPDATE food_densities SET emoji = '🥖', icon_type = 'bread',  icon_bg_color = '#FFF4E0', icon_color = '#D97706' WHERE food_code = 'BANH_MI';
UPDATE food_densities SET emoji = '🍜', icon_type = 'noodle', icon_bg_color = '#FFEBE6', icon_color = '#DC2626' WHERE food_code = 'BUN_BO_HUE';
UPDATE food_densities SET emoji = '🍜', icon_type = 'noodle', icon_bg_color = '#FFF3E0', icon_color = '#EA580C' WHERE food_code = 'BUN_CHA_HA_NOI';
UPDATE food_densities SET emoji = '🍱', icon_type = 'tofu',   icon_bg_color = '#F3F4F6', icon_color = '#4B5563' WHERE food_code = 'BUN_DAU_MAM_TOM';
UPDATE food_densities SET emoji = '🍜', icon_type = 'noodle', icon_bg_color = '#E8F8ED', icon_color = '#16A34A' WHERE food_code = 'BUN_THIT_NUONG';
UPDATE food_densities SET emoji = '🥣', icon_type = 'soup',   icon_bg_color = '#EBF5FF', icon_color = '#2563EB' WHERE food_code = 'CHAO_LONG';
UPDATE food_densities SET emoji = '🌾', icon_type = 'rice',   icon_bg_color = '#ECFDF5', icon_color = '#059669' WHERE food_code = 'COM_DEP';
UPDATE food_densities SET emoji = '🍛', icon_type = 'rice',   icon_bg_color = '#FFEBE0', icon_color = '#D95933' WHERE food_code = 'COM_TAM';
UPDATE food_densities SET emoji = '🍳', icon_type = 'rice',   icon_bg_color = '#FFF7E0', icon_color = '#D97706' WHERE food_code = 'COM_RANG';
UPDATE food_densities SET emoji = '🍜', icon_type = 'noodle', icon_bg_color = '#EBF5FF', icon_color = '#1D4ED8' WHERE food_code = 'PHO_BO';
UPDATE food_densities SET emoji = '🌯', icon_type = 'roll',   icon_bg_color = '#ECFDF5', icon_color = '#10B981' WHERE food_code = 'GOI_CUON';
UPDATE food_densities SET emoji = '🍚', icon_type = 'rice',   icon_bg_color = '#FEF9C3', icon_color = '#CA8A04' WHERE food_code = 'XOI';

-- Tier 2: 10 Atomic Food Ingredients
UPDATE food_densities SET emoji = '🥚', icon_type = 'egg',       icon_bg_color = '#FFF9E6', icon_color = '#EA580C' WHERE food_code = 'BOILED_EGG';
UPDATE food_densities SET emoji = '🥕', icon_type = 'carrot',    icon_bg_color = '#FFF0E6', icon_color = '#EA580C' WHERE food_code = 'CARROT';
UPDATE food_densities SET emoji = '🍗', icon_type = 'meat',      icon_bg_color = '#FFEFE6', icon_color = '#C2410C' WHERE food_code = 'CHICKEN_BREAST';
UPDATE food_densities SET emoji = '🥦', icon_type = 'vegetable', icon_bg_color = '#E8F8ED', icon_color = '#16A34A' WHERE food_code = 'BROCCOLI';
UPDATE food_densities SET emoji = '🥒', icon_type = 'vegetable', icon_bg_color = '#ECFDF5', icon_color = '#059669' WHERE food_code = 'CUCUMBER';
UPDATE food_densities SET emoji = '🍠', icon_type = 'tuber',     icon_bg_color = '#FDF2F8', icon_color = '#BE185D' WHERE food_code = 'SWEET_POTATO';
UPDATE food_densities SET emoji = '🧈', icon_type = 'tofu',      icon_bg_color = '#F8FAFC', icon_color = '#64748B' WHERE food_code = 'TOFU_STEAMED';
UPDATE food_densities SET emoji = '🦐', icon_type = 'seafood',   icon_bg_color = '#FEE2E2', icon_color = '#DC2626' WHERE food_code = 'SHRIMP_BOILED';
UPDATE food_densities SET emoji = '🍚', icon_type = 'rice',      icon_bg_color = '#F1F5F9', icon_color = '#475569' WHERE food_code = 'RICE_WHITE';
UPDATE food_densities SET emoji = '🥩', icon_type = 'meat',      icon_bg_color = '#FEE2E2', icon_color = '#B91C1C' WHERE food_code = 'PORK_GRILLED';

-- Tier 3: 6 Healthy Fruits & Dairy
UPDATE food_densities SET emoji = '🍊', icon_type = 'citrus',     icon_bg_color = '#FFF5EB', icon_color = '#EA580C' WHERE food_code = 'ORANGE';
UPDATE food_densities SET emoji = '🍌', icon_type = 'banana',     icon_bg_color = '#FEF9C3', icon_color = '#CA8A04' WHERE food_code = 'BANANA';
UPDATE food_densities SET emoji = '🍎', icon_type = 'apple',      icon_bg_color = '#FEE2E2', icon_color = '#DC2626' WHERE food_code = 'APPLE';
UPDATE food_densities SET emoji = '🥥', icon_type = 'coconut',    icon_bg_color = '#F5F5F4', icon_color = '#78716C' WHERE food_code = 'COCONUT';
UPDATE food_densities SET emoji = '🥛', icon_type = 'dairy',      icon_bg_color = '#EBF5FF', icon_color = '#0284C7' WHERE food_code = 'SUA_CHUA';
UPDATE food_densities SET emoji = '🍉', icon_type = 'watermelon', icon_bg_color = '#FFE4E6', icon_color = '#E11D48' WHERE food_code = 'WATERMELON';
