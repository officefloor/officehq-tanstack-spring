-- Whether a steward has waived the claim's late charge: from then on it bears none, whatever its
-- overdue state. Once waived, a claim stays waived.
ALTER TABLE claim ADD COLUMN waived BOOLEAN DEFAULT FALSE NOT NULL;
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
