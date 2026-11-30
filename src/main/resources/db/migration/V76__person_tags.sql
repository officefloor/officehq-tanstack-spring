-- A person's tags: sorted and comma separated (no spaces), trimmed and lower-cased; null when none.
ALTER TABLE person ADD COLUMN tags VARCHAR(1000);
-- Altering the table re-creates its history trigger against the table as it was being rebuilt; make it
-- again over the table as it now stands, so every column keeps being written to its history.
DROP TRIGGER person_history;
CREATE TRIGGER person_history AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
