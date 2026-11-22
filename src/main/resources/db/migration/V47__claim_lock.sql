-- Who holds a claim's editor open, and the sheet's today when they opened it: the lock lasts only
-- while the sheet's today is still that date.
ALTER TABLE claim ADD COLUMN locked_by VARCHAR(100);
ALTER TABLE claim ADD COLUMN locked_on DATE;
