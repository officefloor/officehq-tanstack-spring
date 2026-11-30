-- The sheet-today a transferred person arrived on this sheet; null for anyone not transferred in.
ALTER TABLE person ADD COLUMN arrived_on DATE;
-- Altering the table re-creates its history trigger against the table as it was being rebuilt; make it
-- again over the table as it now stands, so every column keeps being written to its history.
DROP TRIGGER person_history;
CREATE TRIGGER person_history AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
