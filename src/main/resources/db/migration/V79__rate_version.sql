-- A rate is kept as versions: setting a rate for a grade and from-date it already has keeps the
-- value it replaces as an older version and adds a new one. The rate row holds the newest version
-- (the one in force) and how many versions it has; rate_version holds every version, oldest first.
ALTER TABLE rate ADD COLUMN versions INT DEFAULT 1 NOT NULL;
CREATE TABLE rate_version (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    rate_id  BIGINT        NOT NULL REFERENCES rate (id),
    version  INT           NOT NULL,
    rate     DECIMAL(7, 2) NOT NULL CHECK (rate >= 0),
    to_date  DATE,
    UNIQUE (rate_id, version)
);
INSERT INTO rate_version (sheet_id, rate_id, version, rate, to_date) SELECT sheet_id, id, 1, rate, to_date FROM rate;
