-- A pool membership may carry a from-date and a to-date (both optional, inclusive); a member whose
-- dates do not include the sheet's today is left out of the pool's total, balance and cuts.
ALTER TABLE pool_member ADD COLUMN from_date DATE;
ALTER TABLE pool_member ADD COLUMN to_date DATE;
-- Altering a table re-creates its history trigger against the table as it was being rebuilt (see V71):
-- make it again.
DROP TRIGGER pool_member_history;
CREATE TRIGGER pool_member_history AFTER INSERT, UPDATE, DELETE ON pool_member FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
