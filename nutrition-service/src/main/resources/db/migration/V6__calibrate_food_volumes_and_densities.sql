-- ==============================================================================
-- V6: Calibrate serving_volume_cm3 and density_g_per_cm3 for physical realism
-- and mathematical consistency (serving_volume_cm3 * density_g_per_cm3 ~= serving_weight_g)
-- ==============================================================================

-- 1. Vietnamese broth-based noodle soups (broth + noodles physical density ~1.02 g/cm3)
UPDATE food_densities
   SET density_g_per_cm3 = 1.0200, serving_volume_cm3 = 441.00
 WHERE food_code IN ('PHO_BO', 'BUN_BO_HUE');

-- 2. Dense fresh/boiled vegetables (aligned with FAO/INFOODS physical densities)
UPDATE food_densities
   SET density_g_per_cm3 = 1.0000, serving_volume_cm3 = 100.00
 WHERE food_code = 'CARROT';

UPDATE food_densities
   SET density_g_per_cm3 = 0.9500, serving_volume_cm3 = 105.00
 WHERE food_code = 'CUCUMBER';

-- 3. Fruits & shredded coconut (eliminates -3.4% to -28.6% V*D vs serving_weight_g drift)
UPDATE food_densities
   SET density_g_per_cm3 = 0.9400, serving_volume_cm3 = 160.00
 WHERE food_code = 'ORANGE';

UPDATE food_densities
   SET density_g_per_cm3 = 0.9500, serving_volume_cm3 = 126.00
 WHERE food_code = 'BANANA';

UPDATE food_densities
   SET density_g_per_cm3 = 0.8500, serving_volume_cm3 = 214.00
 WHERE food_code = 'APPLE';

UPDATE food_densities
   SET density_g_per_cm3 = 0.7000, serving_volume_cm3 = 143.00
 WHERE food_code = 'COCONUT';

UPDATE food_densities
   SET density_g_per_cm3 = 0.9600, serving_volume_cm3 = 260.00
 WHERE food_code = 'WATERMELON';
