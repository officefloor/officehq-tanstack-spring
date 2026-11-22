-- The review SLA in days (blank: none), not dated: a REVIEW claim whose review day plus the SLA is
-- before the sheet's today is late.
ALTER TABLE sheet ADD COLUMN review_sla INT;
-- The sheet's today when the claim went to REVIEW; null when it never did.
ALTER TABLE claim ADD COLUMN review_on DATE;
