-- A pool membership may run from a from-date and/or to a to-date (both inclusive; none: unbounded).
-- A member whose dates do not include the sheet's today is left out of the pool entirely.
ALTER TABLE pool_member ADD COLUMN from_date DATE;
ALTER TABLE pool_member ADD COLUMN to_date DATE;
