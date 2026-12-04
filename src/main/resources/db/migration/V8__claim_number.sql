-- Claim numbers: an opened claim takes the sheet's next number (1, 2, ...), never reused.
-- The sheet keeps the last number it gave out; a DRAFT or VOID claim has no number.
ALTER TABLE sheet ADD COLUMN last_claim_number BIGINT NOT NULL DEFAULT 0;
ALTER TABLE claim ADD COLUMN claim_number BIGINT;
ALTER TABLE claim ADD CONSTRAINT claim_number_unique UNIQUE (sheet_id, claim_number);
