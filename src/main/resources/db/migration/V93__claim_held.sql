-- The sheet's today an OPEN or PENDING claim was held on; null when not held.
ALTER TABLE claim ADD COLUMN held_on DATE;
