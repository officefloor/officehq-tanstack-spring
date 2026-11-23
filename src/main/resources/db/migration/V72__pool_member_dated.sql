-- A pool membership may carry a from-date and a to-date (both inclusive, each optional; null is
-- open-ended). A member whose dates do not include the sheet's today is left out of its pool:
-- not in the total share, not in the balance, no cut.
ALTER TABLE pool_member ADD COLUMN from_date DATE;
ALTER TABLE pool_member ADD COLUMN to_date DATE;
