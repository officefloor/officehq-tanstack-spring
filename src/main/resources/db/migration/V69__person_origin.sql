-- The sheet a transferred person came from (null for anyone not transferred here). A journal trigger
-- reads its table's columns when it is created (see V68): create it again.
ALTER TABLE person ADD COLUMN origin_sheet_id VARCHAR(100);
DROP TRIGGER journal_person;
CREATE TRIGGER journal_person AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
