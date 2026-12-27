-- Support Google OAuth2 Sign-In and Brevo Email OTP verification
ALTER TABLE users
    ADD COLUMN auth_provider VARCHAR(20) NOT NULL DEFAULT 'LOCAL',
    ADD COLUMN google_sub VARCHAR(128) NULL,
    ADD COLUMN email_verified TINYINT(1) NOT NULL DEFAULT 0;

CREATE UNIQUE INDEX idx_users_google_sub ON users (google_sub);
