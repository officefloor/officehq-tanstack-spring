-- A correction: a claim with a negative amount names, by number, the SETTLED claim of the same
-- person it corrects. Any other claim corrects none, and keeps an amount of 0.00 or more.
ALTER TABLE claim ADD COLUMN corrects_number BIGINT;

-- The amount's own check (amount >= 0, unnamed) goes with the column: move the amounts to a new
-- column and check the pair instead.
ALTER TABLE claim ADD COLUMN amount_new DECIMAL(19, 2);
UPDATE claim SET amount_new = amount;
ALTER TABLE claim DROP COLUMN amount;
ALTER TABLE claim ALTER COLUMN amount_new RENAME TO amount;
ALTER TABLE claim ALTER COLUMN amount SET NOT NULL;
ALTER TABLE claim ADD CONSTRAINT claim_correction_names_claim
    CHECK ((amount >= 0 AND corrects_number IS NULL) OR (amount < 0 AND corrects_number IS NOT NULL));
