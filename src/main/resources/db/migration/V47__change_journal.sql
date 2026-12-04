-- The change journal: every change to a row that a claim's figures depend on, with the sheet's
-- today when it was made, so a sheet can be seen as it stood at the end of any date (every change
-- made while the sheet's today was on or before that date, and none made later). One row per
-- inserted, updated or deleted row, in the order the changes happened; old_row/new_row hold the
-- row's values before and after (null for an insert's before and a delete's after). Written by
-- the row triggers below; never changed or removed.
CREATE TABLE change_journal (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL,
    table_name VARCHAR(40)  NOT NULL,
    made_on    DATE         NOT NULL,
    old_row    BLOB,
    new_row    BLOB
);
CREATE INDEX change_journal_sheet ON change_journal (sheet_id, made_on, id);

CREATE TRIGGER journal_sheet AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_sheet_setting AFTER INSERT, UPDATE, DELETE ON sheet_setting FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_rate AFTER INSERT, UPDATE, DELETE ON rate FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_person AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_person_grade AFTER INSERT, UPDATE, DELETE ON person_grade FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_person_hold AFTER INSERT, UPDATE, DELETE ON person_hold FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_period AFTER INSERT, UPDATE, DELETE ON period FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_period_person_total AFTER INSERT, UPDATE, DELETE ON period_person_total FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
