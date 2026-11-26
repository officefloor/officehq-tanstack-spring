-- The pending SLA in days (none: off; not dated): a PENDING claim whose pending day plus it is before
-- the sheet's today is pending-late.
ALTER TABLE sheet ADD COLUMN pending_sla INTEGER;
-- The sheet's today on which the claim last went to PENDING (none: never).
ALTER TABLE claim ADD COLUMN pending_day DATE;
