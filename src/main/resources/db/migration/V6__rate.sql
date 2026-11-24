-- A sheet's rate for a grade: a percent (0.00 or more, two decimals). A grade has at most one rate
-- on a sheet; setting it again replaces it. A grade with no row has no rate.
CREATE TABLE rate (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100)  NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(1)    NOT NULL,
    pct      DECIMAL(5, 2) NOT NULL,
    CONSTRAINT rate_grade CHECK (grade IN ('A', 'B', 'C')),
    CONSTRAINT rate_pct CHECK (pct >= 0),
    CONSTRAINT rate_sheet_grade UNIQUE (sheet_id, grade)
);
