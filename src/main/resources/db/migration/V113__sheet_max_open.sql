-- The most OPEN or PENDING claims a person may have, a whole number: opening a claim (alone, in bulk
-- or by a paste) is refused when its person already has that many. Null (blank): none. Not dated.
ALTER TABLE sheet ADD COLUMN max_open INTEGER;
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
