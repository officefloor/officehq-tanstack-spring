-- Period numbering: from this date (none: off), a claim opened on or after it is numbered within
-- the period containing its date (<period name>-<n>), or X-<n> when no period does. A claim's
-- number, and the number a correction names, become text so they can hold either form.
ALTER TABLE sheet ADD COLUMN period_numbering_from DATE;
ALTER TABLE claim ALTER COLUMN claim_number SET DATA TYPE VARCHAR(120);
ALTER TABLE claim ALTER COLUMN corrects SET DATA TYPE VARCHAR(120);
