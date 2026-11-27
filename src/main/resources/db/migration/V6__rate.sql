-- The sheet's rate for each grade: a percent with two decimals. A grade has at most one rate on a
-- sheet; setting it again replaces it. A grade with no row has no rate.
CREATE TABLE rate (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100)  NOT NULL REFERENCES sheet (id),
    grade    CHAR(1)       NOT NULL CHECK (grade IN ('A', 'B', 'C')),
    pct      DECIMAL(9, 2) NOT NULL CHECK (pct >= 0),
    CONSTRAINT rate_grade_unique UNIQUE (sheet_id, grade)
);
