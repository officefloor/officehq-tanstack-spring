-- A steward may set a claim's due-by directly: true once set so, and a holiday added later leaves it as set.
ALTER TABLE claim ADD COLUMN due_by_set BOOLEAN DEFAULT FALSE NOT NULL;
