-- A settled claim keeps the due it had when it was settled (amount x its person's grade rate / 100,
-- rounded half up to two decimals); null while unsettled, or when there was no rate to settle at.
ALTER TABLE claim ADD COLUMN settled_due DECIMAL(15, 2);
