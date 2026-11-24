-- A pool membership may carry a from-date and a to-date (both optional, inclusive); a to-date is
-- never before the from-date. A member whose dates do not include the sheet's today is left out.
ALTER TABLE pool_member ADD COLUMN from_date DATE;
ALTER TABLE pool_member ADD COLUMN to_date DATE;
ALTER TABLE pool_member ADD CONSTRAINT pool_member_dates
    CHECK (from_date IS NULL OR to_date IS NULL OR to_date >= from_date);
