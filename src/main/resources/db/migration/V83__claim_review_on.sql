-- The day (the sheet's today then) a claim went to REVIEW; null when never in review. A REVIEW claim whose review day
-- plus the sheet's review SLA (review-sla) days is before the sheet's today is review-late.
ALTER TABLE claim ADD COLUMN review_on DATE;
