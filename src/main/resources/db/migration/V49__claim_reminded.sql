-- An OPEN or PENDING claim can be reminded once per sheet-today: the last day a reminder was
-- written for it. NULL: never reminded.
ALTER TABLE claim ADD COLUMN reminded_on DATE;

-- The claim's journal trigger reads the table's columns when it is created: create it again so it
-- knows the new column.
DROP TRIGGER journal_claim;
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
