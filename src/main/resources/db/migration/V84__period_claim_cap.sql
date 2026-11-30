-- A period may cap the number of open claims per person: opening a claim that belongs to it is refused
-- when the person already has that many OPEN or PENDING claims in it. Null (blank): no cap.
ALTER TABLE period ADD COLUMN claim_cap INT;
-- Altering the table re-creates its history trigger against the table being rebuilt (see V71): make it again.
DROP TRIGGER period_history;
CREATE TRIGGER period_history AFTER INSERT, UPDATE, DELETE ON period FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
