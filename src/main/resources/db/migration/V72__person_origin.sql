-- The sheet a transferred person came from; null for anyone not transferred in.
ALTER TABLE person ADD COLUMN origin_sheet VARCHAR(255);
-- Altering a table re-creates its history trigger against the table as it was being rebuilt (see V71):
-- make it again.
DROP TRIGGER person_history;
CREATE TRIGGER person_history AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
