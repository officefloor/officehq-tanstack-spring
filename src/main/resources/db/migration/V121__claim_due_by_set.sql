-- Whether a steward has set the claim's due-by directly: a due-by set this way stays as set (a
-- holiday added later does not work it out again).
ALTER TABLE claim ADD COLUMN due_by_set BOOLEAN DEFAULT FALSE NOT NULL;
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
