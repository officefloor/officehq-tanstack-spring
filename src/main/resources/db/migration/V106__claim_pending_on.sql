-- The day (the sheet's today then) a claim last went to PENDING; null when never pending. A PENDING claim whose
-- pending day plus the sheet's pending SLA (pending-sla) days is before the sheet's today is pending-late.
ALTER TABLE claim ADD COLUMN pending_on DATE;
