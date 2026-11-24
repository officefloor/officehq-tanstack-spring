-- A rate may carry a to-date: it applies through that date (inclusive). A claim dated after the
-- to-date of the rate in force on its date has no rate (n/a). None: no end. Never before from_date.
ALTER TABLE rate ADD COLUMN to_date DATE;
ALTER TABLE rate ADD CONSTRAINT rate_to_after_from CHECK (to_date IS NULL OR from_date IS NULL OR to_date >= from_date);
