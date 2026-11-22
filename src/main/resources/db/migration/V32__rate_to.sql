-- A rate can carry a to-date: the last day it applies. A null to-date applies with no end.
ALTER TABLE rate ADD COLUMN to_date DATE;
