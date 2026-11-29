-- A sheet's pools: a trimmed name, each on the sheet at most once.
CREATE TABLE pool (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200) NOT NULL,
    CONSTRAINT pool_unique UNIQUE (sheet_id, name)
);

-- A pool's members: people on the same sheet, each in a pool at most once, with a share percent
-- (more than 0.00 and at most 100.00).
CREATE TABLE pool_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    pool_id   BIGINT        NOT NULL REFERENCES pool (id),
    person_id BIGINT        NOT NULL REFERENCES person (id),
    share     DECIMAL(5, 2) NOT NULL,
    CONSTRAINT pool_member_once UNIQUE (pool_id, person_id),
    CONSTRAINT pool_member_share CHECK (share > 0 AND share <= 100)
);
CREATE INDEX pool_member_pool ON pool_member (pool_id);
