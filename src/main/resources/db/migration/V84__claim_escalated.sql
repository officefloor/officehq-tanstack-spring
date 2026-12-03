-- A claim reminded at least the sheet's escalation gap after its previous reminder is escalated,
-- once ever: whether it has been.
ALTER TABLE claim ADD COLUMN escalated BOOLEAN NOT NULL DEFAULT FALSE;
