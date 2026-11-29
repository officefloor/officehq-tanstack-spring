-- A claim is escalated at most once ever: when reminded at least the sheet's escalation gap (escalate-after) days
-- after its previous reminder.
ALTER TABLE claim ADD COLUMN escalated BOOLEAN NOT NULL DEFAULT FALSE;
