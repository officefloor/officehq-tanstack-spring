-- The fiscal year start month (1 to 12): a fiscal year runs twelve months from the first day of this
-- month and is named FY<yyyy> by the calendar year that day falls in. 1 unless set. Not dated.
ALTER TABLE sheet ADD COLUMN fiscal_start_month INTEGER NOT NULL DEFAULT 1;
