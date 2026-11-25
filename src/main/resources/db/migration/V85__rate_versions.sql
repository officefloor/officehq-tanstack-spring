-- A rate is kept as versions: setting a rate for a grade and from-date (NULL included) that already
-- has one keeps the value it replaces as an older version and makes the new value the next one.
-- The rate row holds the version in force (the newest) and its number (1 for the first);
-- rate_version holds every older one.
ALTER TABLE rate ADD COLUMN version INTEGER NOT NULL DEFAULT 1;

CREATE TABLE rate_version (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    rate_id  BIGINT        NOT NULL REFERENCES rate (id) ON DELETE CASCADE,
    version  INTEGER       NOT NULL,
    pct      DECIMAL(7, 2) NOT NULL,
    to_date  DATE,
    CONSTRAINT rate_version_unique UNIQUE (rate_id, version)
);
