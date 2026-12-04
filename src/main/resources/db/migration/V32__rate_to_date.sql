-- A rate may end: it applies through its to_date (inclusive); with none it runs until the grade's
-- next rate. A to_date is never before the rate's from_date.
ALTER TABLE rate ADD COLUMN to_date DATE;
ALTER TABLE rate ADD CONSTRAINT rate_to_after_from CHECK (to_date IS NULL OR from_date IS NULL OR to_date >= from_date);
