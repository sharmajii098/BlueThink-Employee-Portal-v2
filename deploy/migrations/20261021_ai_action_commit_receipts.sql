-- BlueThink AI V22.8 - applied ONCE after V22.6 preview migration.
-- Backup the staging database first; do not rerun ALTER statements on an updated schema.
-- The receipt is an after-commit acknowledgement; absence DOES NOT prove the action failed.
ALTER TABLE ai_action_previews
  ADD COLUMN committed_at DATETIME(6) NULL,
  ADD COLUMN business_reference VARCHAR(100) NULL,
  ADD INDEX idx_ai_preview_committed_at (committed_at);

-- Optional validation once deployed (no action payloads or tokens displayed):
-- SELECT COUNT(*) FROM ai_action_previews WHERE state='CONSUMED' AND committed_at IS NOT NULL;
