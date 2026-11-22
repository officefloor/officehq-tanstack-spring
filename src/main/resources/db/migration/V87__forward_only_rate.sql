-- One sequence orders the claims as they are added against the forward-only rates as they are
-- saved: a forward-only rate (one saved with a from-date on or after the sheet's today) applies
-- only to the claims added after it, whose added_seq is above its forward_seq.
CREATE SEQUENCE claim_added_seq START WITH 1;
ALTER TABLE claim ADD COLUMN added_seq BIGINT;
UPDATE claim SET added_seq = NEXT VALUE FOR claim_added_seq;
ALTER TABLE rate_change ADD COLUMN forward_seq BIGINT;
