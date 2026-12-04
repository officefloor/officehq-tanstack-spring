-- A person may carry tags: trimmed, lower-cased, without repeats, sorted and comma separated (null: none).
ALTER TABLE person ADD COLUMN tags VARCHAR(1000);

-- The person's journal trigger reads the table's columns when it is created: create it again so it
-- knows the new column.
DROP TRIGGER journal_person;
CREATE TRIGGER journal_person AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
