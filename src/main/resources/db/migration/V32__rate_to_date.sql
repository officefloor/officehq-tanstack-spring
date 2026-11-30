-- A rate may end: it applies through its to-date (null = no end). A claim dated after the to-date of
-- the rate that would apply to it has no rate in force (its due is n/a).
ALTER TABLE rate ADD COLUMN to_date DATE;
