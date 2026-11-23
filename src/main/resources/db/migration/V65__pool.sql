-- The sheet's pools: a name (trimmed, once per sheet), and its members: a person with a share
-- percent (two decimals, more than 0 and at most 100), each person at most once per pool.
CREATE TABLE pool (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL,
    name VARCHAR(200) NOT NULL,
    CONSTRAINT pool_unique UNIQUE (sheet_id, name)
);

CREATE TABLE pool_member (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    pool_id BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    share DECIMAL(5, 2) NOT NULL,
    CONSTRAINT pool_member_pool FOREIGN KEY (pool_id) REFERENCES pool (id),
    CONSTRAINT pool_member_person FOREIGN KEY (person_id) REFERENCES person (id),
    CONSTRAINT pool_member_unique UNIQUE (pool_id, person_id)
);
