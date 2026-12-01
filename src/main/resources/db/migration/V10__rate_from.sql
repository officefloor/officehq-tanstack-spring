-- A rate may carry a from-date: a grade may have several rates, each applying from its from-date
-- (a rate with none applies from the beginning of time). A grade has at most one rate per
-- from-date (and one with none); setting it again replaces it. Rates are identified by their own id.
CREATE TABLE rate_v10 (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    grade     VARCHAR(1)    NOT NULL,
    from_date DATE,
    rate      DECIMAL(7, 2) NOT NULL CHECK (rate >= 0)
);
INSERT INTO rate_v10 (sheet_id, grade, from_date, rate) SELECT sheet_id, grade, NULL, rate FROM rate;
DROP TABLE rate;
ALTER TABLE rate_v10 RENAME TO rate;
CREATE INDEX rate_sheet_grade ON rate (sheet_id, grade, from_date);
