-- The review SLA in days (none: off; not dated): a REVIEW claim whose review day plus it is before
-- the sheet's today is review-late.
ALTER TABLE sheet ADD COLUMN review_sla INTEGER;
-- The sheet's today on which the claim went to REVIEW (none: never).
ALTER TABLE claim ADD COLUMN review_day DATE;
