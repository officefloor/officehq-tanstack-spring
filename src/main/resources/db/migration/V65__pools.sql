-- The sheet's pools: a name (trimmed, once per sheet), and members, each a person on the sheet once
-- per pool with a share percent (more than 0.00, at most 100.00). A person may be in several pools.
CREATE TABLE pool (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200) NOT NULL,
    CONSTRAINT pool_once UNIQUE (sheet_id, name)
);
CREATE TRIGGER pool_history AFTER INSERT, UPDATE, DELETE ON pool FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TABLE pool_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    pool_id   BIGINT       NOT NULL REFERENCES pool (id),
    person_id BIGINT       NOT NULL REFERENCES person (id),
    share     DECIMAL(5, 2) NOT NULL,
    CONSTRAINT pool_member_once UNIQUE (pool_id, person_id)
);
CREATE TRIGGER pool_member_history AFTER INSERT, UPDATE, DELETE ON pool_member FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
