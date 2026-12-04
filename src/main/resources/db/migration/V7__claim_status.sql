-- A claim's status: DRAFT -> OPEN -> SETTLED, and DRAFT or OPEN -> VOID. New claims start as
-- DRAFT; claims made before statuses existed all counted toward the totals, so they become OPEN.
ALTER TABLE claim ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT', 'OPEN', 'SETTLED', 'VOID'));
UPDATE claim SET status = 'OPEN';
