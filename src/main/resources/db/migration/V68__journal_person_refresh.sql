-- V67 added a column to person without creating its journal trigger again, so the trigger still read
-- the old columns and the as-of view could not put people back. A journal trigger reads its table's
-- columns when it is created: create it again.
DROP TRIGGER journal_person;
CREATE TRIGGER journal_person AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
