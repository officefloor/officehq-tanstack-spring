-- Altering a table re-creates its history trigger against the table being rebuilt (see V71): V79
-- altered plan, V80 and V82 sheet and V81 claim_sequence without making their history triggers again,
-- so changes to those rows went unrecorded (the as-of view lost the sheet's settings). Make them now.
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
DROP TRIGGER plan_history;
CREATE TRIGGER plan_history AFTER INSERT, UPDATE, DELETE ON plan FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
DROP TRIGGER claim_sequence_history;
CREATE TRIGGER claim_sequence_history AFTER INSERT, UPDATE, DELETE ON claim_sequence FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
