-- A steward's flag on a person: its reason and the date it is in force until, inclusive (both null
-- when the person was never flagged). A journal trigger reads its table's columns when it is
-- created (see V68): create it again.
ALTER TABLE person ADD COLUMN flag_reason VARCHAR(200);
ALTER TABLE person ADD COLUMN flag_until DATE;
DROP TRIGGER journal_person;
CREATE TRIGGER journal_person AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
