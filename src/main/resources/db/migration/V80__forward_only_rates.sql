-- A rate saved with a from-date on or after the sheet's today is forward-only: it applies only to
-- claims added after it was saved. after_claim holds the highest claim id in the store when it was
-- saved (null: the rate applies to every claim); an older version keeps the value its version had.
-- A claim is ordered by added_seq, the id it was first added under (kept when the claim is copied
-- to another sheet by a clone or a transfer); null means its own id.
ALTER TABLE rate ADD COLUMN after_claim BIGINT;
ALTER TABLE rate_version ADD COLUMN after_claim BIGINT;
ALTER TABLE claim ADD COLUMN added_seq BIGINT;

-- The journal triggers read the table's columns when they are created: create them again so they
-- know the new columns.
DROP TRIGGER journal_rate;
CREATE TRIGGER journal_rate AFTER INSERT, UPDATE, DELETE ON rate FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
DROP TRIGGER journal_claim;
CREATE TRIGGER journal_claim AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
