-- A rate may carry a from-date: it applies from that date on, until a later-dated rate for the same
-- grade. A rate with no from-date applies from the beginning of time. At most one rate per grade
-- and from-date per sheet (from_key folds "no from-date" into a single key so it is unique too).
ALTER TABLE rate DROP CONSTRAINT rate_sheet_grade_unique;
ALTER TABLE rate ADD COLUMN from_date DATE;
ALTER TABLE rate ADD COLUMN from_key DATE GENERATED ALWAYS AS (COALESCE(from_date, DATE '0001-01-01'));
ALTER TABLE rate ADD CONSTRAINT rate_sheet_grade_from_unique UNIQUE (sheet_id, grade, from_key);
