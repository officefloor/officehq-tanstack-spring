-- Entry date: while set, the default date of a new claim (and of a claim saved with a blank date)
-- in place of the sheet's today; null: off. Not dated.
ALTER TABLE sheet ADD COLUMN entry_date DATE;
