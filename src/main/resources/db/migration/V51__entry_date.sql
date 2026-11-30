-- Entry date: while set, the default date of a new claim (claim form, quick-add, a pasted line with
-- a blank date, a correction) in place of the sheet's today. Null (blank): off, not dated.
ALTER TABLE sheet ADD COLUMN entry_date DATE;
