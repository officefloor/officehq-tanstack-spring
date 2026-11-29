-- A rate is kept as versions: the rate row holds its newest version (the one in force) and how many versions it has;
-- setting a rate for a grade and from-date that already exist keeps the value it replaces here as an older version.
ALTER TABLE rate ADD COLUMN version INT DEFAULT 1 NOT NULL;
CREATE TABLE rate_version (
    id      BIGINT AUTO_INCREMENT PRIMARY KEY,
    rate_id BIGINT        NOT NULL REFERENCES rate (id),
    version INT           NOT NULL,
    rate    DECIMAL(7, 2) NOT NULL CHECK (rate >= 0),
    to_date DATE,
    UNIQUE (rate_id, version)
);
