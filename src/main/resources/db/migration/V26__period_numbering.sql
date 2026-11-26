-- Period numbering: from the sheet's period-numbering-from date (null: off), a claim opened on or
-- after it is numbered within its period, <period name>-<n> (X-<n> for a claim in no period).
-- A claim's number (and the number a correction names) is therefore text; a claim numbered in a
-- series keeps the series (the period name, or X) and its place in it, so each counts from 1.
-- Sheet-wide numbers are kept as they were and the sheet-wide sequence continues.
ALTER TABLE sheet ADD COLUMN period_numbering_from DATE;
ALTER TABLE claim ALTER COLUMN claim_number SET DATA TYPE VARCHAR(255);
ALTER TABLE claim ALTER COLUMN corrects SET DATA TYPE VARCHAR(255);
ALTER TABLE claim ADD COLUMN number_series VARCHAR(255);
ALTER TABLE claim ADD COLUMN number_seq BIGINT;
