-- A rate can carry a to-date: the last day it is in force (inclusive; null is open-ended). A claim
-- dated after the to-date of the rate that would apply to it (the latest from-date on or before
-- its date) has no rate, and so no live due.
ALTER TABLE rate ADD COLUMN to_date DATE;
