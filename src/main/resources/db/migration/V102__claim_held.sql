-- A hold on a single OPEN or PENDING claim: while held, the claim is left out of the live totals
-- as a held person's claims are (a figure bound by a statement stays in).
ALTER TABLE claim ADD COLUMN held BOOLEAN NOT NULL DEFAULT FALSE;
