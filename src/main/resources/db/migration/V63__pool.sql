-- The sheet's pools: a name (trimmed, one row per name) and members. A member is a person on the
-- sheet with a share percent (more than 0.00, at most 100.00); a person is in a pool at most once
-- but may be in several pools. Both are journalled, so the as-of view puts them back as of a date.
CREATE TABLE pool (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name      VARCHAR(200) NOT NULL,
    CONSTRAINT pool_unique UNIQUE (sheet_id, name)
);
CREATE TABLE pool_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    pool_id   BIGINT       NOT NULL REFERENCES pool (id),
    person_id BIGINT       NOT NULL REFERENCES person (id),
    share     DECIMAL(5, 2) NOT NULL CHECK (share > 0 AND share <= 100),
    CONSTRAINT pool_member_unique UNIQUE (pool_id, person_id)
);
CREATE INDEX pool_member_sheet ON pool_member (sheet_id);

CREATE TRIGGER journal_pool AFTER INSERT, UPDATE, DELETE ON pool FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_pool_member AFTER INSERT, UPDATE, DELETE ON pool_member FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
