-- The sheet's list of void reasons: trimmed, once each. While a sheet has any, a void needs one of them.
CREATE TABLE void_reason (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    reason   VARCHAR(200) NOT NULL,
    CONSTRAINT void_reason_once UNIQUE (sheet_id, reason)
);
CREATE TRIGGER void_reason_history AFTER INSERT, UPDATE, DELETE ON void_reason FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
-- The reason a claim was voided with, from the sheet's list; null when voided without one (or not void).
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(200);
-- Altering the table re-creates its history trigger against the table as it was being rebuilt; make it
-- again over the table as it now stands, so every column keeps being written to its history.
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
