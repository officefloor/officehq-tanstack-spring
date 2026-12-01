-- Each opened claim gets the sheet's next number (1, 2, ...): no gaps, never reused. The sheet
-- keeps the last number it gave; a draft has none, and voiding a claim clears it.
ALTER TABLE sheet ADD COLUMN last_claim_number BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN claim_number BIGINT;
