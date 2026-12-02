-- ==============================================================================
-- V6: Track active Access JWT JTI & expiry per Refresh Token session
--     Enables per-session instant Access JWT blacklisting in Redis upon revoke.
-- ==============================================================================

ALTER TABLE refresh_tokens
    ADD COLUMN access_token_jti VARCHAR(64) NULL AFTER platform,
    ADD COLUMN access_token_expires_at DATETIME NULL AFTER access_token_jti;
