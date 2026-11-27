-- A rate may carry a to-date: the last day it applies (none: open-ended). A claim dated after the
-- to-date of the rate that would apply to it (with no later rate in force then) has no rate: n/a.
ALTER TABLE rate ADD COLUMN to_date DATE;
