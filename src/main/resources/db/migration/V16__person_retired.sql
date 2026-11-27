-- A person's retirement date: set means retired (whatever the date); claims dated after it are refused.
ALTER TABLE person ADD COLUMN retired_from DATE;
