-- A claim with a negative amount is a correction: it names, by number, the settled claim of the
-- same person that it corrects. Only a correction may be negative, and only it names a number.
ALTER TABLE claim DROP CONSTRAINT claim_amount_check;
ALTER TABLE claim ADD COLUMN corrects INT;
ALTER TABLE claim ADD CONSTRAINT claim_amount_check
    CHECK ((amount >= 0 AND corrects IS NULL) OR (amount < 0 AND corrects IS NOT NULL));
