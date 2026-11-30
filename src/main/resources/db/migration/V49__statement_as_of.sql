-- A statement taken as of a date (on or before the sheet's today then) records that date; null when
-- it was taken now. The date a statement shows is its as-of date, else the day it was taken.
ALTER TABLE statement ADD COLUMN as_of DATE;
