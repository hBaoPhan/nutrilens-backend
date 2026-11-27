-- Add clinical health conditions and food allergies to user profile (comma-separated canonical codes)
ALTER TABLE users
    ADD COLUMN health_conditions VARCHAR(255) NOT NULL DEFAULT '' AFTER fitness_goal,
    ADD COLUMN allergies VARCHAR(255) NOT NULL DEFAULT '' AFTER health_conditions;
