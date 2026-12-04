-- A claim can be PENDING: a clerk settled it above the clerk limit, and it waits for a steward to
-- approve (SETTLED) or reject (back to OPEN) it. The status column is replaced so its check allows it.
ALTER TABLE claim ADD COLUMN status_new VARCHAR(10) NOT NULL DEFAULT 'DRAFT'
    CHECK (status_new IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'));
UPDATE claim SET status_new = status;
ALTER TABLE claim DROP COLUMN status;
ALTER TABLE claim ALTER COLUMN status_new RENAME TO status;
