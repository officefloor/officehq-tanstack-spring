-- A pool membership may be dated: from (blank: always began) and to (blank: never ends), inclusive.
-- A member whose dates do not include the sheet's today is left out of the pool entirely.
ALTER TABLE pool_member ADD COLUMN from_date DATE;
ALTER TABLE pool_member ADD COLUMN to_date DATE;
