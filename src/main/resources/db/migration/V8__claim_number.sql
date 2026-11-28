-- A claim's number: given when it is opened, the next on its sheet (1, 2, ...), with no gaps and
-- never reused. A DRAFT has none; voiding a claim clears it (the number is not given out again).
-- The sheet keeps the last number it gave out; taking the next one increments it under the
-- sheet row's lock, so two claims opened at the same moment get different numbers.
ALTER TABLE sheet ADD COLUMN last_claim_number INT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN claim_number INT;
CREATE UNIQUE INDEX claim_sheet_number ON claim (sheet_id, claim_number);
