-- The sheet's pools: a name (once per sheet) and its members, each a person with a share percent.
CREATE TABLE pool (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name      VARCHAR(100) NOT NULL,
    CONSTRAINT pool_once UNIQUE (sheet_id, name)
);
CREATE INDEX pool_sheet ON pool (sheet_id);

-- A pool's members: a person at most once per pool, with a share (0.00 < share <= 100.00).
CREATE TABLE pool_member (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    pool_id    BIGINT NOT NULL REFERENCES pool (id),
    person_id  BIGINT NOT NULL REFERENCES person (id),
    share      DECIMAL(5, 2) NOT NULL,
    CONSTRAINT pool_member_once UNIQUE (pool_id, person_id)
);
CREATE INDEX pool_member_pool ON pool_member (pool_id);
