-- An OPEN or PENDING claim may be held: while held and unbound by a statement it counts in no live total.
ALTER TABLE claim ADD COLUMN held BOOLEAN DEFAULT FALSE NOT NULL;
