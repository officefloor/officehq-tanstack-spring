-- A rate is kept as versions: setting a rate for a grade and from-date that already exist keeps the
-- value it replaces as an older version (rate_version) and makes the rate row the newest version.
-- `version` is the rate's version count (the newest version's number); the rate in force is always
-- the rate row (its newest version).
ALTER TABLE rate ADD COLUMN version INT DEFAULT 1 NOT NULL;
-- Altering the table re-creates its history trigger against the table being rebuilt (see V71): make it again.
DROP TRIGGER rate_history;
CREATE TRIGGER rate_history AFTER INSERT, UPDATE, DELETE ON rate FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';

-- The older versions of a rate: the value (and to-date) each version had before it was replaced.
CREATE TABLE rate_version (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(255) NOT NULL,
    rate_id  BIGINT       NOT NULL,
    version  INT          NOT NULL,
    pct      DECIMAL(7, 2) NOT NULL,
    to_date  DATE
);
CREATE INDEX rate_version_rate ON rate_version (rate_id, version);
