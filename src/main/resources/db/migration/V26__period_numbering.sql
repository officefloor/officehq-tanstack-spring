-- Period numbering: from the sheet's period-numbering-from date (null: off), a claim opened while the
-- sheet's today is on or after it is numbered within its period, <period name>-<n> (X-<n> for a claim
-- in no period). Claim numbers, and the number a correction names, are therefore text.
ALTER TABLE sheet ADD COLUMN period_numbering_from DATE;
ALTER TABLE claim ALTER COLUMN claim_number VARCHAR(220);
ALTER TABLE claim ALTER COLUMN corrects_number VARCHAR(220);
