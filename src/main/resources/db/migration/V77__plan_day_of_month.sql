-- A plan repeats either every N days (every_days) or monthly on a day of the month (day_of_month,
-- 1 to 31; a day beyond a month's length falls on its last day). Exactly one of the two is set.
ALTER TABLE plan DROP CONSTRAINT plan_every;
ALTER TABLE plan ALTER COLUMN every_days SET NULL;
ALTER TABLE plan ADD COLUMN day_of_month INT;
ALTER TABLE plan ADD CONSTRAINT plan_repeat CHECK (
    (every_days IS NOT NULL AND every_days >= 1 AND day_of_month IS NULL)
    OR (every_days IS NULL AND day_of_month BETWEEN 1 AND 31));
