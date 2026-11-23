-- A rate is kept as versions: the rate row holds the newest (the one in force) and its version
-- number (the count of versions); each value it replaced is kept in rate_version.
ALTER TABLE rate ADD COLUMN version INT NOT NULL DEFAULT 1;

CREATE TABLE rate_version (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    rate_id  BIGINT        NOT NULL REFERENCES rate (id),
    version  INT           NOT NULL,
    rate     DECIMAL(7, 2) NOT NULL,
    to_date  DATE,
    CONSTRAINT rate_version_rate_version UNIQUE (rate_id, version)
);
