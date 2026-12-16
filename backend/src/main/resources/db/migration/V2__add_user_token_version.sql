-- ============================================================================
-- Project Zeno - invalidate sessions on password change
-- Every JWT embeds the token_version it was issued with. Changing the password
-- increments this column, so all previously issued tokens stop being accepted
-- immediately (the user must sign in again with the new password).
-- ============================================================================

ALTER TABLE users
    ADD COLUMN token_version INT NOT NULL DEFAULT 0 AFTER password;
