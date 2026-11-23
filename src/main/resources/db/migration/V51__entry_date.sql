-- Entry date: while set (null: off), it is the date a new claim takes when none is given, in place
-- of the sheet's today (the claim form, the quick-add bar, a pasted line with a blank date and a
-- correction). It is not dated: it applies as set, until changed.
ALTER TABLE sheet ADD COLUMN entry_date DATE;
