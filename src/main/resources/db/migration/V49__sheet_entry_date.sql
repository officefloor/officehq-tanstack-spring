-- The entry date: while set, the default date of a new claim in place of the sheet's today; null: off.
ALTER TABLE sheet ADD COLUMN entry_date DATE;
