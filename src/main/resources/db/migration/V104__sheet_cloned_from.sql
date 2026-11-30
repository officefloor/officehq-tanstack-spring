-- The sheet a sheet was cloned from (null: not a clone): a grade with no rate in force on a date on
-- the sheet nor on its parents takes the rate of the sheet it was cloned from. Not dated.
ALTER TABLE sheet ADD COLUMN cloned_from VARCHAR(255);
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
