-- A rate can carry a from-date: a grade may have several rates, each in force from its from-date
-- (NULL: from the beginning of time) until the next one. A grade and from-date have at most one rate.
CREATE TABLE rate_dated (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade     VARCHAR(1)   NOT NULL CHECK (grade IN ('A', 'B', 'C')),
    from_date DATE,
    rate      DECIMAL(7, 2) NOT NULL CHECK (rate >= 0)
);
INSERT INTO rate_dated (sheet_id, grade, from_date, rate) SELECT sheet_id, grade, NULL, rate FROM rate;
DROP TABLE rate;
ALTER TABLE rate_dated RENAME TO rate;
CREATE INDEX rate_sheet_grade ON rate (sheet_id, grade);
