-- A steward may withdraw a rate: the newest version of a grade and from-date is removed and the
-- version before it applies again (or, with none before it, the rate is gone). Kept in rate_change
-- so the rates as they stood on an earlier date still work out: a withdrawal is recorded as the
-- set of the version that applies again, or as a withdrawn record that removes the rate.
ALTER TABLE rate_change ADD COLUMN withdrawn BOOLEAN DEFAULT FALSE NOT NULL;
