-- A rate can carry a from-date: a grade may have several rates, one per from-date. A rate with no
-- from-date (null) applies from the beginning of time. A claim uses the rate whose from-date is the
-- latest one on or before its date.
ALTER TABLE rate ADD COLUMN from_date DATE;
ALTER TABLE rate DROP CONSTRAINT rate_sheet_grade;
-- One rate per grade and from-date; NULLS NOT DISTINCT so there is only one "from the start" rate.
ALTER TABLE rate ADD CONSTRAINT rate_sheet_grade_from UNIQUE NULLS NOT DISTINCT (sheet_id, grade, from_date);
