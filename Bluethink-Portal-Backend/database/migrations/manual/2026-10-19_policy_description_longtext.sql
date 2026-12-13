-- BlueThink HRMS / MySQL 8
-- RUN ONCE on the selected portal database after taking a tested backup.
-- Hibernate ddl-auto=update may not widen an existing VARCHAR column.
-- Confirm the current table/column with SHOW COLUMNS FROM policy LIKE 'description';
ALTER TABLE policy
  MODIFY COLUMN description LONGTEXT NULL;
