-- Existing database upgrade; run once after checking SHOW INDEX FROM login_location.
-- No rows are deleted: repeated sign-ins remain audit evidence.
CREATE INDEX idx_login_location_day_employee ON login_location (login_date, employee_id, login_time);
