-- The entry date (none: off): while set, it is the default date of a new claim in place of the
-- sheet's today (the claim form, the quick-add bar, a pasted line with a blank date, a correction).
ALTER TABLE sheet ADD COLUMN entry_date DATE;
