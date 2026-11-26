-- A plan may instead run monthly on a day of the month (1 to 31): then every_days is null and
-- day_of_month holds the day; exactly one of the two is set.
ALTER TABLE plan ALTER COLUMN every_days DROP NOT NULL;
ALTER TABLE plan ADD COLUMN day_of_month INT;
