-- The fiscal year's start month (1 to 12; 1, January, unless set); not dated. A fiscal year is
-- named FY<yyyy> by the calendar year its first day falls in.
ALTER TABLE sheet ADD COLUMN fiscal_start_month INTEGER DEFAULT 1 NOT NULL;
