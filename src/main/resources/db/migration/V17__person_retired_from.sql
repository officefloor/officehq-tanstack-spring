-- A person can be retired from a date; null while they are not retired. A person with a date set
-- counts as retired at once, whatever the date. Claims dated after it are refused.
ALTER TABLE person ADD COLUMN retired_from DATE;
