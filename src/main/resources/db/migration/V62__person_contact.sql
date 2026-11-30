-- A person's contact: trimmed and lower-cased as entered, unique on the sheet; null when none.
ALTER TABLE person ADD COLUMN contact VARCHAR(200);
CREATE INDEX person_sheet_contact ON person (sheet_id, contact);
-- Altering the table re-creates its history trigger against the table as it was being rebuilt; make it
-- again over the table as it now stands, so every column keeps being written to its history.
DROP TRIGGER person_history;
CREATE TRIGGER person_history AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
-- V61 altered claim and sheet without making their history triggers again: make them now too.
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
