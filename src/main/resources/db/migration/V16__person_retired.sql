-- A person can be retired from a date: no claim dated after it can be added or saved for them, and
-- they are left out of the people list unless retired people are shown. NULL: not retired.
ALTER TABLE person ADD COLUMN retired_from DATE;
