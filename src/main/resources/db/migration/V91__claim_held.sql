-- An OPEN or PENDING claim may be held and released with a toggle: while held (and still OPEN or PENDING) it counts in
-- no live total, exactly as a held person's claims; a claim bound by a statement still does.
ALTER TABLE claim ADD COLUMN held BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE asof_claim ADD COLUMN held BOOLEAN NOT NULL DEFAULT FALSE;
