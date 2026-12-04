-- A claim may carry an external reference (trimmed; null: none), unique on its sheet without regard to case.
ALTER TABLE claim ADD COLUMN ref VARCHAR(200);
ALTER TABLE claim ADD COLUMN ref_key VARCHAR(200);
CREATE UNIQUE INDEX claim_ref_key ON claim (sheet_id, ref_key);

-- The claim's journal trigger reads the table's columns when it is created: create it again so it
-- knows the new columns.
DROP TRIGGER journal_claim;
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
