-- Incremental MySQL 8 migration from BlueThinkPortal_REMINDERS_SOURCE_UPDATE_2026-10-19.
-- Stop all application instances and back up the database + uploads first.
-- DDL auto-commits in MySQL. Test against a restored staging copy before deployment.
-- This file is not a bootstrap schema. It deliberately refuses a different baseline.
-- Re-running is safe for the columns/tables created here; existing data is not overwritten.
DELIMITER $$
DROP PROCEDURE IF EXISTS bt_release_preflight$$
CREATE PROCEDURE bt_release_preflight()
BEGIN
 IF (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN
 ('portal_meetings','portal_meeting_reminders','employee_letter_requests','salary')) <> 4 THEN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Wrong baseline: required portal tables are missing';
 END IF;
 IF EXISTS(SELECT 1 FROM salary WHERE employee_profile_id IS NOT NULL GROUP BY employee_profile_id,month,year HAVING COUNT(*)>1) THEN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Duplicate payroll periods exist. Reconcile them before applying this migration';
 END IF;
END$$
CALL bt_release_preflight()$$
DROP PROCEDURE bt_release_preflight$$
DROP PROCEDURE IF EXISTS bt_add_column$$
CREATE PROCEDURE bt_add_column(IN t VARCHAR(64), IN c VARCHAR(64), IN d TEXT)
BEGIN
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=t AND column_name=c) THEN
  SET @ddl=CONCAT('ALTER TABLE `',t,'` ADD COLUMN `',c,'` ',d);
  PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
 END IF;
END$$
DELIMITER ;
CALL bt_add_column('portal_meetings','version','BIGINT DEFAULT 0');
CALL bt_add_column('portal_meetings','time_zone','VARCHAR(80) DEFAULT ''Asia/Kolkata''');
CALL bt_add_column('portal_meeting_reminders','version','BIGINT DEFAULT 0');
CALL bt_add_column('portal_meeting_reminders','next_attempt_at','DATETIME(6) NULL');
CALL bt_add_column('portal_meeting_reminders','delivery_key','VARCHAR(100) NULL');
CALL bt_add_column('portal_meeting_reminders','kind','VARCHAR(16) NOT NULL DEFAULT ''REMINDER''');
CALL bt_add_column('portal_meeting_reminders','minutes_before','INT NULL');
CALL bt_add_column('portal_meeting_reminders','meeting_sequence','INT NOT NULL DEFAULT 0');
CALL bt_add_column('portal_meeting_reminders','claimed_at','DATETIME(6) NULL');
CALL bt_add_column('portal_meeting_reminders','claim_token','VARCHAR(36) NULL');
CALL bt_add_column('portal_meeting_reminders','created_by','VARCHAR(80) NULL');
CALL bt_add_column('portal_meeting_reminders','retry_reason','VARCHAR(400) NULL');
CALL bt_add_column('employee_letter_requests','version','BIGINT DEFAULT 0');
CALL bt_add_column('employee_letter_requests','template_id','BIGINT NULL');
CALL bt_add_column('employee_letter_requests','preparation_input','LONGTEXT NULL');
CALL bt_add_column('employee_letter_requests','prepared_snapshot','LONGTEXT NULL');
CALL bt_add_column('employee_letter_requests','approved_snapshot_hash','VARCHAR(64) NULL');
CALL bt_add_column('employee_letter_requests','letter_source_fingerprint','VARCHAR(64) NULL');
CALL bt_add_column('employee_letter_requests','prepared_by','VARCHAR(255) NULL');
CALL bt_add_column('employee_letter_requests','prepared_at','DATETIME(6) NULL');
CALL bt_add_column('employee_letter_requests','letter_approved_by','VARCHAR(255) NULL');
CALL bt_add_column('employee_letter_requests','issued_pdf','LONGBLOB NULL');
CALL bt_add_column('employee_letter_requests','issued_pdf_hash','VARCHAR(64) NULL');
CALL bt_add_column('salary','payroll_reconciliation_id','BIGINT NULL');
CALL bt_add_column('salary','payroll_source_fingerprint','VARCHAR(64) NULL');
CALL bt_add_column('salary','payroll_approved_by','VARCHAR(255) NULL');
CALL bt_add_column('salary','overtime_pay','DOUBLE NULL');

ALTER TABLE portal_meeting_reminders MODIFY status VARCHAR(24) NOT NULL;
-- Do not blindly send rows inherited from old workers. Their outcomes may be unknown.
UPDATE portal_meeting_reminders
SET status=CASE WHEN status IN ('PENDING','SENDING','RETRY') THEN 'DELIVERY_UNKNOWN' ELSE status END,
 last_error=CASE WHEN status='DELIVERY_UNKNOWN' THEN 'Legacy delivery requires review before retry' ELSE last_error END,
 delivery_key=CONCAT('LEGACY:',id),next_attempt_at=send_at
WHERE delivery_key IS NULL;
ALTER TABLE portal_meeting_reminders MODIFY delivery_key VARCHAR(100) NOT NULL;
DELIMITER $$
DROP PROCEDURE IF EXISTS bt_replace_outbox_unique$$
CREATE PROCEDURE bt_replace_outbox_unique()
BEGIN
 DECLARE idx VARCHAR(64);
 SELECT index_name INTO idx FROM information_schema.statistics
 WHERE table_schema=DATABASE() AND table_name='portal_meeting_reminders' AND non_unique=0 AND index_name<>'PRIMARY'
 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)= 'meeting_id,recipient,send_at' LIMIT 1;
 IF NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='portal_meeting_reminders' AND index_name='uq_meeting_delivery_key') THEN
  CREATE UNIQUE INDEX uq_meeting_delivery_key ON portal_meeting_reminders(meeting_id,recipient,delivery_key);
 END IF;
 IF idx IS NOT NULL THEN
  SET @ddl=CONCAT('ALTER TABLE portal_meeting_reminders DROP INDEX `',idx,'`');
  PREPARE stmt FROM @ddl;EXECUTE stmt;DEALLOCATE PREPARE stmt;
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='portal_meeting_reminders' AND index_name='idx_meeting_outbox_due') THEN
  CREATE INDEX idx_meeting_outbox_due ON portal_meeting_reminders(status,next_attempt_at);
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='salary' AND index_name='uq_salary_profile_period') THEN
  CREATE UNIQUE INDEX uq_salary_profile_period ON salary(employee_profile_id,month,year);
 END IF;
END$$
CALL bt_replace_outbox_unique()$$
DROP PROCEDURE bt_replace_outbox_unique$$
DROP PROCEDURE bt_add_column$$
DELIMITER ;

CREATE TABLE IF NOT EXISTS calendar_connections (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,version BIGINT DEFAULT 0,
 owner_id VARCHAR(80) NOT NULL,provider VARCHAR(16) NOT NULL,
 encrypted_access_token TEXT,encrypted_refresh_token TEXT,access_expires_at DATETIME(6),
 status VARCHAR(32) NOT NULL,connected_at DATETIME(6),last_synced_at DATETIME(6),last_error VARCHAR(240),
 CONSTRAINT uq_calendar_owner_provider UNIQUE(owner_id,provider)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS calendar_oauth_states (
 state_hash VARCHAR(64) NOT NULL PRIMARY KEY,owner_id VARCHAR(80) NOT NULL,provider VARCHAR(16) NOT NULL,
 encrypted_verifier VARCHAR(1000) NOT NULL,expires_at DATETIME(6) NOT NULL,consumed BIT(1) NOT NULL DEFAULT 0,
 INDEX idx_calendar_state_expiry(expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS calendar_event_links (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,version BIGINT DEFAULT 0,
 connection_id BIGINT NOT NULL,meeting_id BIGINT NOT NULL,remote_id VARCHAR(1000),
 last_sequence INT NOT NULL DEFAULT -1,attempted_sequence INT NOT NULL DEFAULT -1,status VARCHAR(24) NOT NULL,
 attempts INT NOT NULL DEFAULT 0,next_attempt_at DATETIME(6),synced_at DATETIME(6),last_error VARCHAR(240),
 CONSTRAINT uq_calendar_link UNIQUE(connection_id,meeting_id),
 CONSTRAINT fk_calendar_connection FOREIGN KEY(connection_id) REFERENCES calendar_connections(id),
 CONSTRAINT fk_calendar_meeting FOREIGN KEY(meeting_id) REFERENCES portal_meetings(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS payroll_reconciliations (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,version BIGINT DEFAULT 0,profile_id BIGINT NOT NULL,
 employee_user_id VARCHAR(80) NOT NULL,period VARCHAR(7) NOT NULL,status VARCHAR(20) NOT NULL,
 input_json LONGTEXT NOT NULL,report_json LONGTEXT NOT NULL,source_fingerprint VARCHAR(64) NOT NULL,
 created_by VARCHAR(80) NOT NULL,approved_by VARCHAR(80),created_at DATETIME(6),approved_at DATETIME(6),consumed_at DATETIME(6),
 CONSTRAINT uq_payroll_reconciliation_period UNIQUE(profile_id,period)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS hr_letter_templates (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,version BIGINT DEFAULT 0,template_code VARCHAR(60) NOT NULL,
 revision INT NOT NULL,letter_type VARCHAR(40) NOT NULL,title VARCHAR(140) NOT NULL,
 company_name VARCHAR(200) NOT NULL,company_address VARCHAR(1000) NOT NULL,verification_email VARCHAR(254) NOT NULL,
 cin VARCHAR(80),signatory_name VARCHAR(120) NOT NULL,signatory_designation VARCHAR(120) NOT NULL,
 body LONGTEXT NOT NULL,status VARCHAR(20) NOT NULL,created_by VARCHAR(80) NOT NULL,approved_by VARCHAR(80),
 created_at DATETIME(6),approved_at DATETIME(6),CONSTRAINT uq_letter_template_revision UNIQUE(template_code,revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- Existing provisional letters are intentionally NOT converted into official issued PDFs.
-- Legacy payroll is retained as read-only history, not auto-certified by this migration.
