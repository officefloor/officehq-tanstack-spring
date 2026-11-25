-- The sheet's rounding policy date (none: the sheet's today). A claim dated before it rounds half
-- up; one dated on or after it rounds half to even.
ALTER TABLE sheet ADD COLUMN policy_date DATE;
