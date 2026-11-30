-- The review SLA in days: a REVIEW claim whose review day plus these days is before the sheet's
-- today is review-late. Null (blank): none. Not dated.
ALTER TABLE sheet ADD COLUMN review_sla INTEGER;
-- The sheet's today when the claim went to REVIEW; null when it never has.
ALTER TABLE claim ADD COLUMN review_day DATE;
