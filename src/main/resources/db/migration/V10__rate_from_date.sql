-- A rate may carry a from-date: a grade may have several rates, each applying from its from-date
-- (a rate with no from-date applies from the beginning of time). A claim uses the rate whose
-- from-date is the latest one on or before the claim's date. A grade has at most one rate per
-- from-date (and at most one with none); setting it again replaces it.
ALTER TABLE rate ADD COLUMN from_date DATE;
ALTER TABLE rate DROP CONSTRAINT rate_grade_unique;
ALTER TABLE rate ADD CONSTRAINT rate_grade_from_unique UNIQUE NULLS NOT DISTINCT (sheet_id, grade, from_date);
