-- A rate may carry a to-date: it applies through it (inclusive). Null: it runs on until a later rate.
ALTER TABLE rate ADD COLUMN to_date DATE;
