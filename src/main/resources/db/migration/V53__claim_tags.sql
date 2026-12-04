-- A claim may carry tags: trimmed, lower-cased, without repeats, sorted and comma separated (null: none).
ALTER TABLE claim ADD COLUMN tags VARCHAR(1000);

-- The claim's journal trigger reads the table's columns when it is created: create it again so it
-- knows the new column.
DROP TRIGGER journal_claim;
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
