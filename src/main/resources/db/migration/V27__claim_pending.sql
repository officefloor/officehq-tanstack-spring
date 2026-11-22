-- A clerk's settle above the clerk limit leaves the claim PENDING until a steward approves
-- (SETTLED) or rejects (back to OPEN) it.
ALTER TABLE claim DROP CONSTRAINT claim_status_check;
ALTER TABLE claim ADD CONSTRAINT claim_status_check
    CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'));
