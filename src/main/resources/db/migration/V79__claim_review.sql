-- A claim whose due is above the review threshold in force on its date goes to REVIEW when opened,
-- until a steward reviews it (OPEN). The status column is replaced so its check allows it, and the
-- claim's journal trigger is created again to read the columns as they now are.
ALTER TABLE claim ADD COLUMN status_new VARCHAR(10) NOT NULL DEFAULT 'DRAFT'
    CHECK (status_new IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'DELETED', 'REVIEW'));
UPDATE claim SET status_new = status;
ALTER TABLE claim DROP COLUMN status;
ALTER TABLE claim ALTER COLUMN status_new RENAME TO status;
DROP TRIGGER journal_claim;
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
