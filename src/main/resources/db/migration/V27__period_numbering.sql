-- Period numbering: from this date (null: off), while the sheet's today is on or after it, a claim
-- opened is numbered within the period its date falls in, <period name>-<n> counting from 1 in each
-- period, or X-<n> in a sequence of its own when its date is in no period. Claims opened before keep
-- their sheet-wide numbers, and the sheet-wide sequence (last_claim_number) carries on when it is off.
ALTER TABLE sheet ADD COLUMN period_numbering_from DATE;

-- A claim's number is now shown text: a sheet-wide number (1, 2, ...) or a period number (P1-1, X-1).
ALTER TABLE claim ALTER COLUMN claim_number SET DATA TYPE VARCHAR(250);
-- A correction names the number of the claim it corrects, in the same form.
ALTER TABLE claim ALTER COLUMN corrects SET DATA TYPE VARCHAR(250);

-- For a period number: the sequence it was given in (the period's name, or X) and its place in it.
ALTER TABLE claim ADD COLUMN number_series VARCHAR(200);
ALTER TABLE claim ADD COLUMN number_seq BIGINT;
