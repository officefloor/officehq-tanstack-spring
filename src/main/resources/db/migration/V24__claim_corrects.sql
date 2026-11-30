-- Corrections: a claim with a negative amount names, by number, the SETTLED claim of the same
-- person that it corrects (null for an ordinary claim). The amount may now be negative, but only
-- for a correction: the old unnamed "amount >= 0" check goes with the column it was declared on.
ALTER TABLE claim ADD COLUMN corrects BIGINT;
ALTER TABLE claim ADD COLUMN signed_amount DECIMAL(19, 2);
UPDATE claim SET signed_amount = amount;
ALTER TABLE claim DROP COLUMN amount;
ALTER TABLE claim ALTER COLUMN signed_amount RENAME TO amount;
ALTER TABLE claim ALTER COLUMN amount SET NOT NULL;
ALTER TABLE claim ADD CONSTRAINT claim_amount_correction CHECK (amount >= 0 OR corrects IS NOT NULL);
