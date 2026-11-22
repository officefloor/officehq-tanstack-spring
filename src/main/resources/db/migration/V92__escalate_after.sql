-- The escalation gap in days (blank: off), not dated: reminding a claim whose previous reminder was at
-- least that many days before the sheet's today writes ESCALATE, once per claim ever.
ALTER TABLE sheet ADD COLUMN escalate_after INT;
-- Whether the claim was ever escalated.
ALTER TABLE claim ADD COLUMN escalated BOOLEAN NOT NULL DEFAULT FALSE;
