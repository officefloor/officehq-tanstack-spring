-- The user named as the person's approver: they may approve or reject the person's PENDING claims as a
-- steward may. Null (or blank) when none is named.
ALTER TABLE person ADD COLUMN approver VARCHAR(200);
-- Altering the table re-creates its history trigger against the table as it was being rebuilt; make it
-- again over the table as it now stands, so every column keeps being written to its history.
DROP TRIGGER person_history;
CREATE TRIGGER person_history AFTER INSERT, UPDATE, DELETE ON person FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
