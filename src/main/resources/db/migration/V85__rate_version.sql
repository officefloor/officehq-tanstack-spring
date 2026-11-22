-- A rate is kept as versions: setting a rate for a grade and from-date that already exist keeps the
-- value it replaces as an older version and adds a new one. The rate row holds the newest version
-- (the one in force) and its version number, which is also how many versions it has.
ALTER TABLE rate ADD COLUMN version INT DEFAULT 1 NOT NULL;

-- Every version of a rate, oldest first: version 1 is the first value set.
CREATE TABLE rate_version (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    rate_id  BIGINT        NOT NULL REFERENCES rate (id),
    version  INT           NOT NULL,
    pct      DECIMAL(7, 2) NOT NULL,
    to_date  DATE,
    CONSTRAINT rate_version_pct_check CHECK (pct >= 0)
);
CREATE UNIQUE INDEX rate_version_rate_version_uq ON rate_version (rate_id, version);

-- Each existing rate starts as its first version.
INSERT INTO rate_version (rate_id, version, pct, to_date) SELECT id, 1, pct, to_date FROM rate;
