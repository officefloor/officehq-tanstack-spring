-- Claim numbers: a claim gets the sheet's next number when it is opened (1, 2, ...; no gaps, never
-- reused). A draft has no number; voiding a claim clears it (the number is not given out again).
ALTER TABLE sheet ADD COLUMN last_claim_number BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN claim_number BIGINT;
