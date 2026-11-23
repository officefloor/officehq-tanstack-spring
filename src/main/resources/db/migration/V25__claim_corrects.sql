-- A claim with a negative amount is a correction: it names, by number, the settled claim of the
-- same person that it corrects (null for any other claim).
ALTER TABLE claim ADD COLUMN corrects BIGINT;

-- The amount may now be negative. V5's CHECK (amount >= 0) has no name of its own, so the column is
-- rebuilt without it (dropping the column drops the check on it).
ALTER TABLE claim ADD COLUMN amount_signed DECIMAL(14, 2);
UPDATE claim SET amount_signed = amount;
ALTER TABLE claim DROP COLUMN amount;
ALTER TABLE claim ALTER COLUMN amount_signed RENAME TO amount;
ALTER TABLE claim ALTER COLUMN amount SET NOT NULL;
