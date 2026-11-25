-- A rate can carry a from-date: a grade may have several rates, each in force from its from-date
-- until the next one. A rate with no from-date (NULL) applies from the beginning of time. A grade
-- has at most one rate per from-date (NULL included); setting it again replaces it.
ALTER TABLE rate ADD COLUMN from_date DATE;
ALTER TABLE rate DROP CONSTRAINT rate_sheet_grade_unique;
ALTER TABLE rate ADD CONSTRAINT rate_sheet_grade_from_unique UNIQUE NULLS NOT DISTINCT (sheet_id, grade, from_date);
