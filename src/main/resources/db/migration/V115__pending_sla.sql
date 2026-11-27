-- The sheet's pending SLA (whole days; null: none; not dated). A PENDING claim whose pending day plus the
-- SLA is before the sheet's today is late pending.
ALTER TABLE sheet ADD COLUMN pending_sla INT;
-- The sheet's today when the claim last went to PENDING; none when it never has.
ALTER TABLE claim ADD COLUMN pending_on DATE;
UPDATE claim SET pending_on = (
    SELECT MAX(l.log_date) FROM claim_log l WHERE l.claim_id = claim.id AND l.status = 'PENDING')
WHERE status = 'PENDING';
