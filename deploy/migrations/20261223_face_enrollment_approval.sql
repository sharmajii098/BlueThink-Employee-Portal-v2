-- HR approval of face registrations. Adds two empty columns; safe to run more than once.
-- Apply before starting a backend that contains face approval: production validates the schema.
SET @has_column := (SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'face_enrollments' AND column_name = 'approved_by');
SET @ddl := IF(@has_column = 0,
               'ALTER TABLE face_enrollments ADD COLUMN approved_by VARCHAR(80) NULL, ADD COLUMN approved_at DATETIME(6) NULL',
               'SELECT ''face approval columns already present''');
PREPARE face_approval_step FROM @ddl;
EXECUTE face_approval_step;
DEALLOCATE PREPARE face_approval_step;
