-- Whether the claim is held: an open claim on hold, not bound by a statement, is left out of the live totals.
ALTER TABLE claim ADD COLUMN held BOOLEAN NOT NULL DEFAULT FALSE;
