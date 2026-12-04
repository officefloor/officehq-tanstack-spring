-- A person's contact: stored trimmed and lower-cased; NULL for none. No two people on a sheet
-- share a contact, so the store itself refuses a duplicate.
ALTER TABLE person ADD COLUMN contact VARCHAR(200);
ALTER TABLE person ADD CONSTRAINT person_contact_unique UNIQUE (sheet_id, contact);

-- The person's journal trigger reads the table's columns when it is created: create it again so it
-- knows the new column.
DROP TRIGGER journal_person;
CREATE TRIGGER journal_person AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
