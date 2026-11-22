-- A plan may instead run monthly on a day of the month (1 to 31): then it has a day and no
-- every-N-days interval. Exactly one of the two is set.
ALTER TABLE plan ALTER COLUMN every_days SET NULL;
ALTER TABLE plan ADD COLUMN day_of_month INT;
ALTER TABLE plan ADD CONSTRAINT plan_day_check CHECK (day_of_month BETWEEN 1 AND 31);
ALTER TABLE plan ADD CONSTRAINT plan_cadence_check
    CHECK ((every_days IS NULL AND day_of_month IS NOT NULL) OR (every_days IS NOT NULL AND day_of_month IS NULL));
