-- Claim numbers: a claim gets the sheet's next number when it is opened (1, 2, ... per sheet, no
-- gaps, never reused). The sheet keeps the last number it gave out. A draft has no number, and a
-- voided claim's number is cleared (and not given out again).
ALTER TABLE sheet ADD COLUMN last_claim_number BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN claim_number BIGINT;
