-- A period may cap how many OPEN or PENDING claims each person may have in it; null for no cap.
ALTER TABLE period ADD COLUMN claim_cap INT;

-- The period's journal trigger reads the table's columns when it is created: create it again so it
-- knows the new column.
DROP TRIGGER journal_period;
CREATE TRIGGER journal_period AFTER INSERT, UPDATE, DELETE ON period FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
