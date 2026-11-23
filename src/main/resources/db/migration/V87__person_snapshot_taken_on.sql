-- A snapshot line keeps the day it was taken on: the sheet's new today when the line was written
-- (the day being left is snapshot_day). Seen as of a day, only the lines taken by then show. Lines
-- written before this have none and are taken as of their day.
ALTER TABLE person_snapshot ADD COLUMN taken_on DATE;
