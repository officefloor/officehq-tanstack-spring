-- The user name who may approve or reject the person's PENDING claims as a steward may (null: none).
-- A journal trigger reads its table's columns when it is created (see V68): create it again.
ALTER TABLE person ADD COLUMN approver VARCHAR(200);
DROP TRIGGER journal_person;
CREATE TRIGGER journal_person AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
