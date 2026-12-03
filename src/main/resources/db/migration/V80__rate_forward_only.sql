-- A rate saved with a from-date on or after the sheet's today is forward-only: it applies only to
-- claims added after it was saved. forward_after is the highest claim id there was when it was
-- saved (only claims with a higher id take it); null: the rate applies to every claim.
ALTER TABLE rate ADD COLUMN forward_after BIGINT;
ALTER TABLE rate_change ADD COLUMN forward_after BIGINT;
