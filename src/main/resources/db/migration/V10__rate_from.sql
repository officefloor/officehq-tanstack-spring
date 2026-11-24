-- A rate may carry a from-date: it applies to claims dated on or after it, until a later from-date
-- of the same grade takes over. A rate with no from-date applies from the beginning of time. A grade
-- may have several rates, at most one per from-date (including at most one with none); setting a
-- rate for a grade and from-date that already exist replaces it. from_key is the from-date with the
-- empty one folded to a fixed earliest date, so the uniqueness also holds for the empty from-date.
ALTER TABLE rate ADD COLUMN from_date DATE;
ALTER TABLE rate DROP CONSTRAINT rate_sheet_grade;
ALTER TABLE rate ADD COLUMN from_key DATE GENERATED ALWAYS AS (COALESCE(from_date, DATE '0001-01-01'));
ALTER TABLE rate ADD CONSTRAINT rate_sheet_grade_from UNIQUE (sheet_id, grade, from_key);
