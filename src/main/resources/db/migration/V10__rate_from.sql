-- A rate can carry a from-date: the first day it applies. A null from-date applies from the
-- beginning of time. A grade may have several rates on a sheet, at most one per from-date (the
-- service keeps a single null from-date per grade, since a unique index lets nulls repeat).
DROP INDEX rate_sheet_grade_uq;
ALTER TABLE rate ADD COLUMN from_date DATE;
CREATE UNIQUE INDEX rate_sheet_grade_from_uq ON rate (sheet_id, grade, from_date);
