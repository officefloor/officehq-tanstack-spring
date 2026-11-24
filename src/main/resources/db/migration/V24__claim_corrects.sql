-- A claim with a negative amount is a correction: it names, by number, a SETTLED claim of the same
-- person that it corrects. Only a correction may have a negative amount, and only a correction
-- names a claim it corrects.
ALTER TABLE claim ADD COLUMN corrects_number BIGINT;
ALTER TABLE claim DROP CONSTRAINT claim_amount;
ALTER TABLE claim ADD CONSTRAINT claim_amount CHECK (
    (amount >= 0 AND corrects_number IS NULL) OR (amount < 0 AND corrects_number IS NOT NULL));
