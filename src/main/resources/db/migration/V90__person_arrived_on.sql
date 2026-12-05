-- The sheet's today on which a transferred person arrived here (null for anyone not transferred
-- here): a transfer can be undone on that day only. A journal trigger reads its table's columns when
-- it is created (see V68): create it again.
ALTER TABLE person ADD COLUMN arrived_on DATE;
DROP TRIGGER journal_person;
CREATE TRIGGER journal_person AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
