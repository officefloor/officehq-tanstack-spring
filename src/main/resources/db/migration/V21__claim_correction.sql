-- A claim with a negative amount is a correction: it names, by number, the SETTLED claim of the same person that it
-- corrects. The amount loses its "0.00 or more" check (rebuilt without it), and a claim gains the number it corrects
-- (null for any claim that is not a correction).
ALTER TABLE claim ADD COLUMN amount_signed DECIMAL(12, 2);
UPDATE claim SET amount_signed = amount;
ALTER TABLE claim DROP COLUMN amount;
ALTER TABLE claim ALTER COLUMN amount_signed RENAME TO amount;
ALTER TABLE claim ALTER COLUMN amount SET NOT NULL;
ALTER TABLE claim ADD COLUMN corrects INT;
