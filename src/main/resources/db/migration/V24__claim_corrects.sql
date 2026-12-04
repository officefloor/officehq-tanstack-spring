-- A claim with a negative amount is a correction: it names, by number, the SETTLED claim of the
-- same person it corrects (corrects). The amount may now be below 0.00 (only for a correction),
-- so the column is rebuilt without its old "amount >= 0" check.
ALTER TABLE claim ADD COLUMN amount_signed DECIMAL(15, 2);
UPDATE claim SET amount_signed = amount;
ALTER TABLE claim DROP COLUMN amount;
ALTER TABLE claim ALTER COLUMN amount_signed RENAME TO amount;
ALTER TABLE claim ALTER COLUMN amount SET NOT NULL;
ALTER TABLE claim ADD COLUMN corrects BIGINT;
