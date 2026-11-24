-- Whether the claim has been escalated: once per claim ever, when a reminder comes at least the
-- sheet's escalate-after days after the reminder before it.
ALTER TABLE claim ADD COLUMN escalated BOOLEAN NOT NULL DEFAULT FALSE;
