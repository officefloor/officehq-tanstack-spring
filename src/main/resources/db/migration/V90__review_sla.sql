-- The sheet's review SLA (whole days; null: none; not dated). A REVIEW claim whose review day plus the
-- SLA is before the sheet's today is late for review.
ALTER TABLE sheet ADD COLUMN review_sla INT;
-- The sheet's today when the claim last went to REVIEW; none when it never has.
ALTER TABLE claim ADD COLUMN review_on DATE;
UPDATE claim SET review_on = (
    SELECT MAX(l.log_date) FROM claim_log l WHERE l.claim_id = claim.id AND l.status = 'REVIEW')
WHERE status = 'REVIEW';
