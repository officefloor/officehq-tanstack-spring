-- Forward-only rates. A rate saved with a from-date on or after the sheet's today applies only to
-- claims added after it was saved: forward_after holds the highest claim id there was when it was
-- saved (null: the rate applies to every claim). A claim is judged by its added_seq: the id it was
-- added with (kept when a claim is copied to a cloned sheet, and carried by a split).
ALTER TABLE claim ADD COLUMN added_seq BIGINT;
UPDATE claim SET added_seq = id;
ALTER TABLE rate ADD COLUMN forward_after BIGINT;
ALTER TABLE rate_version ADD COLUMN forward_after BIGINT;
ALTER TABLE rate_log ADD COLUMN forward_after BIGINT;
