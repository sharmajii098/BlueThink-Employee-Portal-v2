-- BACK UP first. Maintenance window: stop all old application instances.
-- All sessions are intentionally revoked; employees must sign in again.
UPDATE user_session SET is_active = false, logout_at = CURRENT_TIMESTAMP, jwt_token = NULL;
ALTER TABLE user_session MODIFY COLUMN jwt_token VARCHAR(71) NULL;
CREATE INDEX idx_user_session_fingerprint ON user_session(jwt_token);
-- V26 stores sha256:<64 hexadecimal digits> in the legacy-named jwt_token column.
-- Never roll back to the old binary while V26 sessions are present. Revoke again first.
