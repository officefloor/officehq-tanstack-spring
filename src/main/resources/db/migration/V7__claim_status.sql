-- A claim's status: DRAFT -> OPEN -> SETTLED; a DRAFT or OPEN claim may be VOID.
-- Only OPEN and SETTLED claims count toward claimed and what is due.
ALTER TABLE claim ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'DRAFT';
ALTER TABLE claim ADD CONSTRAINT claim_status_check CHECK (status IN ('DRAFT', 'OPEN', 'SETTLED', 'VOID'));
