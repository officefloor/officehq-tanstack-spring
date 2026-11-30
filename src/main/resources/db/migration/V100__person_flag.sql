-- A steward's flag on a person: its reason and the date (inclusive) it is in force until; null when unflagged.
ALTER TABLE person ADD COLUMN flag_reason VARCHAR(200);
ALTER TABLE person ADD COLUMN flag_until DATE;
-- Altering the table re-creates its history trigger against the table as it was being rebuilt; make it
-- again over the table as it now stands, so every column keeps being written to its history.
DROP TRIGGER person_history;
CREATE TRIGGER person_history AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
