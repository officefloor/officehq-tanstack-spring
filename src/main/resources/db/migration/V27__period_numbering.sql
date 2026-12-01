-- Period numbering: from this date (null: off) a claim opened is numbered within its period
-- (<period>-<n>), or X-<n> when in no period. A claim's number and the number a correction names
-- become text; a claim numbered in a series keeps the series and its place in it.
ALTER TABLE sheet ADD COLUMN period_numbering_from DATE;
ALTER TABLE claim ALTER COLUMN claim_number SET DATA TYPE VARCHAR(255);
ALTER TABLE claim ALTER COLUMN corrects SET DATA TYPE VARCHAR(255);
ALTER TABLE claim ADD COLUMN number_series VARCHAR(255);
ALTER TABLE claim ADD COLUMN number_seq BIGINT;
