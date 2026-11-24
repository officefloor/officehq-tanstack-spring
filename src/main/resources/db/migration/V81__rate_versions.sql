-- A rate is kept as versions: setting a rate for a grade and from-date that already exist keeps the
-- value it replaces as an older version (rate_version) and makes the new one the rate's newest
-- version. version_no is the rate's version count (the newest version's number); the rate row
-- always holds the newest version, which is the one in force.
ALTER TABLE rate ADD COLUMN version_no INT DEFAULT 1 NOT NULL;
ALTER TABLE rate ADD CONSTRAINT rate_version_no CHECK (version_no >= 1);

-- The older versions of a sheet's rates, by grade and from-date (empty: from the beginning of time).
CREATE TABLE rate_version (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100)  NOT NULL REFERENCES sheet (id),
    grade      VARCHAR(1)    NOT NULL,
    from_date  DATE,
    version_no INT           NOT NULL,
    pct        DECIMAL(5, 2) NOT NULL,
    to_date    DATE
);
CREATE INDEX rate_version_sheet ON rate_version (sheet_id, grade, from_date, version_no);
