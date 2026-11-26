-- Normalize legacy ENUM gender column to VARCHAR(10) matching JPA entity validation
ALTER TABLE users MODIFY COLUMN gender VARCHAR(10) NOT NULL DEFAULT 'OTHER';
