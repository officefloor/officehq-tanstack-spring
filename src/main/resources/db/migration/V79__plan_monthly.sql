-- A plan may instead run monthly on a day of the month (1 to 31): then it has no interval of days.
ALTER TABLE plan ALTER COLUMN every_days SET NULL;
ALTER TABLE plan ADD COLUMN day_of_month INT;
