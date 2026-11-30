-- Whether the period is locked by a steward: a locked period cannot be reopened until unlocked.
ALTER TABLE period ADD COLUMN locked BOOLEAN DEFAULT FALSE NOT NULL;
-- Altering the table re-creates its history trigger against the table being rebuilt (see V71): make it again.
DROP TRIGGER period_history;
CREATE TRIGGER period_history AFTER INSERT, UPDATE, DELETE ON period FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
