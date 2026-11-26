-- The sheet's rate for each grade: a percent with two decimals. At most one per grade per sheet;
-- a grade with no row has no rate.
CREATE TABLE rate (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(1)    NOT NULL,
    pct      DECIMAL(7, 2) NOT NULL CHECK (pct >= 0),
    CONSTRAINT rate_sheet_grade_unique UNIQUE (sheet_id, grade)
);
