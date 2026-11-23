-- A claim's status: DRAFT, then OPEN, then SETTLED; DRAFT or OPEN may be VOID. Only OPEN and
-- SETTLED claims count toward totals.
ALTER TABLE claim ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT', 'OPEN', 'SETTLED', 'VOID'));
