-- A person can be retired from a date: set (whatever the date) means the person counts as retired.
-- A claim dated after it is refused. NULL for a person who is not retired.
ALTER TABLE person ADD COLUMN retired_from DATE;
