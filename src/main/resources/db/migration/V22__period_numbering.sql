-- Numbering per period: while the sheet's "period-numbering-from" setting is a date on or before its today, a claim
-- opened is numbered within its period (<period name>-<n>, from 1 in each period) or, dated in no period, X-<n> in a
-- sequence of its own. A claim keeps the number shown (number_label: the sheet-wide number as text, or the period
-- label), and the sequence it was taken from (number_seq: P<period id> or X) with its place in it (number_in_seq);
-- a claim numbered sheet-wide has none of those two. The sheet-wide claim_number sequence is untouched by them.
ALTER TABLE claim ADD COLUMN number_label VARCHAR(220);
UPDATE claim SET number_label = CAST(claim_number AS VARCHAR) WHERE claim_number IS NOT NULL;
ALTER TABLE claim ADD COLUMN number_seq VARCHAR(40);
ALTER TABLE claim ADD COLUMN number_in_seq INT;
CREATE UNIQUE INDEX claim_sheet_number_label ON claim (sheet_id, number_label);
CREATE UNIQUE INDEX claim_sheet_number_seq ON claim (sheet_id, number_seq, number_in_seq);
-- A correction names the claim it corrects by the number shown: now text.
ALTER TABLE claim ADD COLUMN corrects_label VARCHAR(220);
UPDATE claim SET corrects_label = CAST(corrects AS VARCHAR) WHERE corrects IS NOT NULL;
ALTER TABLE claim DROP COLUMN corrects;
ALTER TABLE claim ALTER COLUMN corrects_label RENAME TO corrects;
