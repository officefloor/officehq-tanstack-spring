-- The escalation gap (none: off; not dated): reminding a claim whose previous reminder was at least
-- this many days before the sheet's today escalates it, once per claim ever.
ALTER TABLE sheet ADD COLUMN escalate_after INTEGER;
-- Whether the claim has been escalated (it never is again).
ALTER TABLE claim ADD COLUMN escalated BOOLEAN DEFAULT FALSE NOT NULL;
