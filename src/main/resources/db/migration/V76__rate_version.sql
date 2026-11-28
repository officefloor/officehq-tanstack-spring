-- A rate is kept as versions: setting a rate for a grade and from-date that already exist keeps the
-- value it replaces as an older version and makes the new one the rate in force. The rate row holds
-- the newest version, and its version is how many versions it has (1 when set once).
ALTER TABLE rate ADD COLUMN version INT NOT NULL DEFAULT 1 CHECK (version >= 1);

-- The older versions of a rate: each a value it held before it was replaced, numbered from 1.
CREATE TABLE rate_version (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100)  NOT NULL REFERENCES sheet (id),
    rate_id  BIGINT        NOT NULL REFERENCES rate (id),
    version  INT           NOT NULL CHECK (version >= 1),
    pct      DECIMAL(9, 2) NOT NULL CHECK (pct >= 0),
    to_date  DATE,
    CONSTRAINT rate_version_unique UNIQUE (rate_id, version)
);
