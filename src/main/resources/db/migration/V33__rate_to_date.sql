-- A rate can carry a to-date (NULL: none): it then applies through that date and no further. A
-- claim dated after the to-date of the rate that would apply to it has no rate (n/a), unless a later
-- rate is in force on its date. The to-date is never before the from-date.
ALTER TABLE rate ADD COLUMN to_date DATE;
ALTER TABLE rate ADD CONSTRAINT rate_dates CHECK (to_date IS NULL OR from_date IS NULL OR to_date >= from_date);
