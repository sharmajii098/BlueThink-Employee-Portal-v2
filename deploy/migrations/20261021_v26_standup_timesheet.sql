-- Only for databases that have NOT already added the V25.2 fields.
-- Inspect INFORMATION_SCHEMA first; do not run this twice. MySQL DDL auto-commits.
ALTER TABLE timesheet ADD COLUMN entry_source VARCHAR(20) NULL DEFAULT 'MANUAL',
 ADD COLUMN standup_update_id BIGINT NULL,
 ADD CONSTRAINT uk_timesheet_standup_update UNIQUE (standup_update_id);
-- Nullable source references preserve existing manual/historical rows.
