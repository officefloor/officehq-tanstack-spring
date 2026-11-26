-- The sheet's escalation gap (whole days; null: off; not dated). Reminding a claim whose previous
-- reminder was at least that many days before the sheet's today writes ESCALATE, once per claim ever.
ALTER TABLE sheet ADD COLUMN escalate_after INT;
ALTER TABLE claim ADD COLUMN escalated BOOLEAN NOT NULL DEFAULT FALSE;
