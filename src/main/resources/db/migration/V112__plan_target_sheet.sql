-- A plan may name one of its sheet's descendants: its claims are then generated on that sheet, for the
-- person of the same name there. Null: the plan's own sheet and person.
ALTER TABLE plan ADD COLUMN target_sheet_id VARCHAR(200);
-- Altering a table re-creates its history trigger against the table being rebuilt (see V85): make it again.
DROP TRIGGER plan_history;
CREATE TRIGGER plan_history AFTER INSERT, UPDATE, DELETE ON plan FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
