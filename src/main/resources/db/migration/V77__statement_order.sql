-- A statement's place among its person's statements (the last is the highest). Statements carried to a
-- person by a merge or a transfer are placed before that person's own, so their last stays theirs.
ALTER TABLE statement ADD COLUMN list_order BIGINT;
UPDATE statement SET list_order = id;
ALTER TABLE statement ALTER COLUMN list_order SET NOT NULL;
-- Altering the table re-creates its history trigger against the table as it was being rebuilt; make it
-- again over the table as it now stands, so every column keeps being written to its history.
DROP TRIGGER statement_history;
CREATE TRIGGER statement_history AFTER INSERT, UPDATE, DELETE ON statement FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
