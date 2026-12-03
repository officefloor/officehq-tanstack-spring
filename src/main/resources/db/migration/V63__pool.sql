-- The sheet's pools: a name (trimmed, at most once on a sheet) and its members, each a person of
-- the sheet with a share percent (more than 0.00, at most 100.00), each person at most once a pool.
CREATE TABLE pool (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200) NOT NULL,
    CONSTRAINT pool_sheet_name UNIQUE (sheet_id, name)
);
CREATE TABLE pool_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    pool_id   BIGINT        NOT NULL REFERENCES pool (id),
    person_id BIGINT        NOT NULL REFERENCES person (id),
    share     DECIMAL(5, 2) NOT NULL,
    CONSTRAINT pool_member_once UNIQUE (pool_id, person_id)
);
