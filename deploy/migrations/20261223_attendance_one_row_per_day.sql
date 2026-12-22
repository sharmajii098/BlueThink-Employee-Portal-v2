-- One attendance row per employee per day. The code already looks up today's row before creating
-- one; this stops two simultaneous punches (two tabs, a double click) from creating a second row.
-- Safe to run more than once. If duplicates already exist, CREATE UNIQUE INDEX fails and changes nothing.
SET @has_index := (SELECT COUNT(*) FROM information_schema.statistics
                   WHERE table_schema = DATABASE() AND table_name = 'attendance' AND index_name = 'uq_attendance_employee_attendance_date');
SET @ddl := IF(@has_index = 0,
               'CREATE UNIQUE INDEX uq_attendance_employee_attendance_date ON attendance (employee_id, attendance_date)',
               'SELECT ''uq_attendance_employee_attendance_date already present''');
PREPARE attendance_step FROM @ddl;
EXECUTE attendance_step;
DEALLOCATE PREPARE attendance_step;

SET @has_index := (SELECT COUNT(*) FROM information_schema.statistics
                   WHERE table_schema = DATABASE() AND table_name = 'attendance' AND index_name = 'uq_attendance_employee_date');
SET @ddl := IF(@has_index = 0,
               'CREATE UNIQUE INDEX uq_attendance_employee_date ON attendance (employee_id, date)',
               'SELECT ''uq_attendance_employee_date already present''');
PREPARE attendance_step FROM @ddl;
EXECUTE attendance_step;
DEALLOCATE PREPARE attendance_step;
