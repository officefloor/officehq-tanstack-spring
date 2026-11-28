-- Whether the claim is held (CLAIM_HELD written; CLAIM_RELEASED clears it): an OPEN or PENDING held
-- claim, unless bound by a statement, is left out of the live totals as a held person's claims are.
ALTER TABLE claim ADD COLUMN held BOOLEAN DEFAULT FALSE NOT NULL;
