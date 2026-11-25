-- Forward-only rates. Every claim carries the number it was added under (added_seq, from one
-- sequence, larger for a claim added later, whatever path added it). A rate version saved with a
-- from-date on or after the sheet's today keeps the sequence's value at the time it was saved
-- (forward_after): it applies only to claims added after it (added_seq greater). NULL: it applies
-- to every claim.
CREATE SEQUENCE claim_added_seq START WITH 1;

ALTER TABLE claim ADD COLUMN added_seq BIGINT DEFAULT NEXT VALUE FOR claim_added_seq;
UPDATE claim SET added_seq = NEXT VALUE FOR claim_added_seq WHERE added_seq IS NULL;

ALTER TABLE rate ADD COLUMN forward_after BIGINT;
ALTER TABLE rate_version ADD COLUMN forward_after BIGINT;
