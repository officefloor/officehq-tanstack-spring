-- Fiscal year start month (1 to 12, not dated): a fiscal year FY<yyyy> runs from the first day of
-- this month in yyyy for twelve months.
ALTER TABLE sheet ADD COLUMN fiscal_start_month INTEGER NOT NULL DEFAULT 1;
