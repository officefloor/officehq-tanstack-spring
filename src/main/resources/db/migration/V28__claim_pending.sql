-- A claim may now be PENDING: a clerk settled it with its due above the clerk limit, and it waits
-- for a steward to approve it (SETTLED) or reject it (back to OPEN). The status column is rebuilt
-- so its check allows the new value.
ALTER TABLE claim ADD COLUMN status_new VARCHAR(10) NOT NULL DEFAULT 'DRAFT'
    CHECK (status_new IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'));
UPDATE claim SET status_new = status;
ALTER TABLE claim DROP COLUMN status;
ALTER TABLE claim ALTER COLUMN status_new RENAME TO status;
