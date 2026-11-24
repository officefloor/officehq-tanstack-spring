-- Pending SLA in days (null: none), not dated: a PENDING claim whose pending day (the sheet's today
-- when it last went to PENDING, kept in its status log) plus these days is before the sheet's today is late.
ALTER TABLE sheet ADD COLUMN pending_sla INTEGER;
