-- A pool membership may run over dates: from its from-date to its to-date (inclusive; either may be
-- none: open-ended). A member whose dates do not include the sheet's today is left out of its pool:
-- not in the total share, not in the balance, no cut. Existing memberships are undated.
ALTER TABLE pool_member ADD COLUMN from_date DATE;
ALTER TABLE pool_member ADD COLUMN to_date DATE;
ALTER TABLE pool_member ADD CONSTRAINT pool_member_dates_ordered
    CHECK (from_date IS NULL OR to_date IS NULL OR to_date >= from_date);
