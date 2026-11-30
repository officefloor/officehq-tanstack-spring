-- A rate saved with a from-date on or after the sheet's today is forward-only: it applies only to
-- claims added after it was saved. `forward_after` is the highest claim mark (see claim.added_mark)
-- there was when it was saved; it applies to a claim only when the claim's mark is above it. Null:
-- the rate applies to every claim.
ALTER TABLE rate ADD COLUMN forward_after BIGINT;
-- The order a claim was added in, across the store: null for its own id; a claim cloned to another
-- sheet keeps the mark of the claim it copies (it was added then).
ALTER TABLE claim ADD COLUMN added_mark BIGINT;
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71): make them again.
DROP TRIGGER rate_history;
CREATE TRIGGER rate_history AFTER INSERT, UPDATE, DELETE ON rate FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
