-- Escalation gap in days (null: off): reminding a claim whose previous reminder was at least this
-- many days before the sheet's today escalates it, once per claim.
ALTER TABLE sheet ADD COLUMN escalate_after INTEGER;
ALTER TABLE claim ADD COLUMN escalated BOOLEAN NOT NULL DEFAULT FALSE;
