-- V56 and V58 added columns to claim and sheet without creating their journal triggers again, so
-- the triggers still read the old columns and the as-of view could not put those rows back.
-- A journal trigger reads its table's columns when it is created: create them again.
DROP TRIGGER journal_claim;
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
DROP TRIGGER journal_sheet;
CREATE TRIGGER journal_sheet AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
