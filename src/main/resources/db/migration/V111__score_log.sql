-- The score log switch: while on, changing the sheet's today writes a SCORE line per person (in list
-- order) with their score on the day being left, before the SNAPSHOT lines. Off by default. Not dated.
ALTER TABLE sheet ADD COLUMN score_log BOOLEAN DEFAULT FALSE NOT NULL;
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
