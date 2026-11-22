-- The sheet's rate for each grade: a percent with two decimals. A grade has at most one rate on a
-- sheet; a grade with no row has no rate.
CREATE TABLE rate (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(1)   NOT NULL,
    pct      DECIMAL(7, 2) NOT NULL,
    CONSTRAINT rate_grade_check CHECK (grade IN ('A', 'B', 'C')),
    CONSTRAINT rate_pct_check CHECK (pct >= 0)
);
CREATE UNIQUE INDEX rate_sheet_grade_uq ON rate (sheet_id, grade);
