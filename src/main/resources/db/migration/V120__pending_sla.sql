-- The pending SLA in days (blank: none), not dated: a PENDING claim whose pending day plus the SLA
-- is before the sheet's today is late.
ALTER TABLE sheet ADD COLUMN pending_sla INT;
-- The sheet's today when the claim last went to PENDING; null when it never did.
ALTER TABLE claim ADD COLUMN pending_on DATE;
