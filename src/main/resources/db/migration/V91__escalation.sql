-- Escalation gap: reminding a claim whose previous reminder was at least this many days before the
-- sheet's today escalates it (an ESCALATE audit line), once per claim ever. Null (blank): off. Not dated.
ALTER TABLE sheet ADD COLUMN escalate_after INTEGER;
-- Whether the claim has been escalated (it never is again).
ALTER TABLE claim ADD COLUMN escalated BOOLEAN DEFAULT FALSE NOT NULL;
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
