-- The user a steward assigned a REVIEW claim to review (trimmed); null when no one has been assigned.
-- It stays on the claim once reviewed: only a REVIEW claim counts toward its assignee's reviews.
ALTER TABLE claim ADD COLUMN review_assignee VARCHAR(100);

-- The claim's journal trigger reads the table's columns when it is created: create it again so it
-- knows the new column.
DROP TRIGGER journal_claim;
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
