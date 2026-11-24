-- A due-by a steward set directly on a claim stays as set: a holiday added later does not move it.
ALTER TABLE claim ADD COLUMN due_by_set BOOLEAN NOT NULL DEFAULT FALSE;
