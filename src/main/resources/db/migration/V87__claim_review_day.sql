-- The sheet's today when the claim went to REVIEW (its review day); null when it never has.
ALTER TABLE claim ADD COLUMN review_day DATE;

-- The claim's journal trigger reads the table's columns when it is created: create it again so it
-- knows the new column.
DROP TRIGGER journal_claim;
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
