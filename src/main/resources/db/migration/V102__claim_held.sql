-- Whether the claim is held: while OPEN or PENDING and bound by no statement, it counts in no live total.
ALTER TABLE claim ADD COLUMN held BOOLEAN DEFAULT FALSE NOT NULL;
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
