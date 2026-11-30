-- The sheet's default grade: the grade a person added by the quick-add bar, or by an import line with
-- a blank grade, takes. Null (blank): A. Not dated.
ALTER TABLE sheet ADD COLUMN default_grade VARCHAR(1);
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
