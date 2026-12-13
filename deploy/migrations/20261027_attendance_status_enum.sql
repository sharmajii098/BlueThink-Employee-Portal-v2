-- Existing employees_db only. Back up first and inspect SHOW COLUMNS FROM attendance.
-- Execute ONLY if status is an ENUM missing one of these values, and after verifying
-- that the current column contains no additional values that this statement would remove.
-- Fresh installs already contain this definition. The app never runs this file automatically.
ALTER TABLE attendance MODIFY COLUMN status
 ENUM('PRESENT','ABSENT','LATE','LEAVE','HALF_DAY','HOLIDAY','WEEKEND','UNVERIFIED') NULL;
