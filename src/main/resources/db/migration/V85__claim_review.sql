-- A claim may now be in REVIEW: opened with its due above the review threshold in force on its
-- date, it waits (unnumbered, counting in no total) for a steward's review to make it OPEN. The
-- status column is rebuilt so its check allows the new value. The review threshold itself is a
-- dated sheet setting (key review-threshold), kept with the others in sheet_setting.
ALTER TABLE claim ADD COLUMN status_new VARCHAR(10) NOT NULL DEFAULT 'DRAFT'
    CHECK (status_new IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'DELETED', 'REVIEW'));
UPDATE claim SET status_new = status;
ALTER TABLE claim DROP COLUMN status;
ALTER TABLE claim ALTER COLUMN status_new RENAME TO status;
