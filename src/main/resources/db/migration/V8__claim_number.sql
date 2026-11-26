-- Claim numbers: a claim gets the next number on its sheet when it is opened (1, 2, ...), with no
-- gaps and never reused. The sheet holds the last number given out; a voided claim's number is
-- cleared but not given out again. A draft has no number.
ALTER TABLE sheet ADD COLUMN last_claim_number BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN claim_number BIGINT;
CREATE UNIQUE INDEX claim_sheet_number ON claim (sheet_id, claim_number);
