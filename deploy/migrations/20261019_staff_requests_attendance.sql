-- V14 incremental migration on the supplied POLICY_DESCRIPTION_LONGTEXT_FIX baseline.
-- Apply after the previous collaboration/payroll, payroll-policy and policy LONGTEXT migrations.
-- Stop application instances, back up, and rehearse on staging. MySQL 8 DDL auto-commits.
-- This is not an empty-database bootstrap. No attendance history is fabricated.
DELIMITER $$
DROP PROCEDURE IF EXISTS bt_staff_request_upgrade$$
CREATE PROCEDURE bt_staff_request_upgrade()
BEGIN
 IF (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('attendance','standup_settings')) <> 2 THEN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Wrong baseline: attendance and standup_settings must exist';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='attendance' AND column_name='corrected_by') THEN
  ALTER TABLE attendance ADD COLUMN corrected_by VARCHAR(255) NULL;
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='attendance' AND column_name='correction_reason') THEN
  ALTER TABLE attendance ADD COLUMN correction_reason VARCHAR(1000) NULL;
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='attendance' AND column_name='corrected_at') THEN
  ALTER TABLE attendance ADD COLUMN corrected_at DATETIME(6) NULL;
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='attendance' AND column_name='check_out_date_time') THEN
  ALTER TABLE attendance ADD COLUMN check_out_date_time DATETIME(6) NULL;
 END IF;
 ALTER TABLE standup_settings MODIFY meeting_url VARCHAR(1000) NOT NULL;
 -- Remove only the shipped example URL. Keep real organization meeting links.
 UPDATE standup_settings SET meeting_url='' WHERE meeting_url='https://meet.zoho.in/zdep-vaj-gyb';
 -- Legacy standup settings do not drive the real meeting email outbox.
 UPDATE standup_settings SET reminders_enabled=FALSE WHERE reminders_enabled=TRUE;
END$$
CALL bt_staff_request_upgrade()$$
DROP PROCEDURE bt_staff_request_upgrade$$
DELIMITER ;
