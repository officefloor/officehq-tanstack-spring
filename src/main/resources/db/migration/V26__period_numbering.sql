-- Period numbering: from this date (blank: off), a claim opened on or after it is numbered within
-- its period, <period name>-<n>, or X-<n> when its date is in no period.
ALTER TABLE sheet ADD COLUMN period_numbering_from DATE;
-- The number a claim shows: its sheet-wide number ("1", "2", ...) or its number in a series
-- ("P1-1", "X-1"). number_series names the series (the period's id, or X) and number_seq the
-- place in it; both are null for a sheet-wide number.
ALTER TABLE claim ADD COLUMN number_label VARCHAR(120);
ALTER TABLE claim ADD COLUMN number_series VARCHAR(40);
ALTER TABLE claim ADD COLUMN number_seq INT;
UPDATE claim SET number_label = CAST(claim_number AS VARCHAR(120)) WHERE claim_number IS NOT NULL;
CREATE UNIQUE INDEX claim_sheet_series_seq_idx ON claim (sheet_id, number_series, number_seq);
-- A correction names the claim it corrects by the number it shows.
ALTER TABLE claim ALTER COLUMN corrects SET DATA TYPE VARCHAR(120);
