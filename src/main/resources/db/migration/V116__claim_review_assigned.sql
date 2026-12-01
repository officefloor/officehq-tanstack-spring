-- The user a steward has assigned a REVIEW claim to (trimmed); null when never assigned. It stays
-- with the claim after its review.
ALTER TABLE claim ADD COLUMN review_assigned VARCHAR(200);
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
