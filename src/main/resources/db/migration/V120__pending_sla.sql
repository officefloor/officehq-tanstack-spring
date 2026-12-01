-- The pending SLA in days: a PENDING claim whose pending day plus these days is before the sheet's
-- today is pending-late. Null (blank): none. Not dated.
ALTER TABLE sheet ADD COLUMN pending_sla INTEGER;
-- The sheet's today when the claim last went to PENDING; null when it never has.
ALTER TABLE claim ADD COLUMN pending_day DATE;
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
