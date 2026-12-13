-- BlueThink AI V22.6. Apply to staging FIRST, then take a production backup.
-- Required when application-prod.properties uses ddl-auto=validate.
-- Do not store plaintext confirmation tokens in this table.
CREATE TABLE IF NOT EXISTS ai_action_previews (
  token_hash VARCHAR(64) NOT NULL PRIMARY KEY,
  actor_id VARCHAR(100) NOT NULL,
  actor_role VARCHAR(40) NOT NULL,
  action_type VARCHAR(40) NOT NULL,
  payload_json TEXT NOT NULL,
  target_employee_id VARCHAR(100) NULL,
  state VARCHAR(16) NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  INDEX idx_ai_preview_actor_state_expiry (actor_id, state, expires_at),
  INDEX idx_ai_preview_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
