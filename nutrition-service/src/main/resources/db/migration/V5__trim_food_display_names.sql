-- ==============================================================================
-- V5: Trim trailing/leading spaces in food_densities.display_name
--     Uses CHAR_LENGTH comparison because MySQL utf8mb4_unicode_ci is a PAD SPACE
--     collation where 'Phở Bò ' = 'Phở Bò' evaluates to TRUE.
-- ==============================================================================

UPDATE food_densities
SET display_name = TRIM(display_name)
WHERE CHAR_LENGTH(display_name) <> CHAR_LENGTH(TRIM(display_name));
