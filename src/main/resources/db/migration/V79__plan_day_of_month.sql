-- A plan may instead run monthly on a day of the month (1 to 31): every_days is then empty and
-- day_of_month holds the day. Exactly one of the two is set.
ALTER TABLE plan DROP CONSTRAINT plan_every;
ALTER TABLE plan ALTER COLUMN every_days SET NULL;
ALTER TABLE plan ADD COLUMN day_of_month INT;
ALTER TABLE plan ADD CONSTRAINT plan_every CHECK (every_days IS NULL OR every_days >= 1);
ALTER TABLE plan ADD CONSTRAINT plan_day CHECK (day_of_month IS NULL OR day_of_month BETWEEN 1 AND 31);
ALTER TABLE plan ADD CONSTRAINT plan_repeat CHECK ((every_days IS NULL) <> (day_of_month IS NULL));
