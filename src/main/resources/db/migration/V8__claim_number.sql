-- Claim numbers: an OPEN or SETTLED claim carries the sheet's next number (1, 2, ...), given when
-- it is opened, with no gaps and never reused. A draft has none; voiding a claim clears it.
-- The sheet keeps the last number it gave out.
ALTER TABLE sheet ADD COLUMN last_claim_number BIGINT NOT NULL DEFAULT 0;
ALTER TABLE claim ADD COLUMN claim_number BIGINT;
