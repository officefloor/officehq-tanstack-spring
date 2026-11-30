-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85): V94
-- altered sheet and claim without making their history triggers again, so changes to those rows went
-- unrecorded (and a sheet viewed as of a date lost them). Make them now.
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
