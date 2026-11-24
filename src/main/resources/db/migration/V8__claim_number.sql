-- Claim numbers: when a claim is opened it takes the sheet's next number (1, 2, ...), with no gaps
-- and never reused. The sheet keeps the last number it gave out; a draft has no number and voiding
-- a claim clears its number (which is not given out again).
ALTER TABLE sheet ADD COLUMN last_claim_number BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN claim_number BIGINT;
ALTER TABLE claim ADD CONSTRAINT claim_number_unique UNIQUE (sheet_id, claim_number);
