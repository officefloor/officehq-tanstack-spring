-- Period numbering: from this date (null: off) a claim opened is numbered within its period
-- (<period>-<n>), or X-<n> when its date is in no period. A claim's number (and the number a
-- correction names) is therefore text; sheet-wide numbers are kept as their digits.
ALTER TABLE sheet ADD COLUMN period_numbering_from DATE;
ALTER TABLE claim ALTER COLUMN claim_number SET DATA TYPE VARCHAR(220);
ALTER TABLE claim ALTER COLUMN corrects SET DATA TYPE VARCHAR(220);
-- The sequence a period-numbered claim's number was taken from (P<period id>, or X for no period)
-- and its place in it; null for a sheet-wide number.
ALTER TABLE claim ADD COLUMN number_seq VARCHAR(40);
ALTER TABLE claim ADD COLUMN number_seq_n BIGINT;
