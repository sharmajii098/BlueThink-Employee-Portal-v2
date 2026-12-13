-- V28. Apply ONCE to an existing schema after a backup and staging rehearsal.
-- Accelerates scoped AI timesheet summaries and latest-entry lookups.
-- Verify that idx_timesheet_employee_date_status is absent before applying.
CREATE INDEX idx_timesheet_employee_date_status ON timesheet (employee_id, date, status);
