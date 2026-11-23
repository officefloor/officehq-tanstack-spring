-- The sheet's rate for each grade: a percent with two decimals. A grade with no row has no rate.
CREATE TABLE rate (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(1)   NOT NULL,
    rate     DECIMAL(7, 2) NOT NULL CHECK (rate >= 0),
    CONSTRAINT rate_sheet_grade UNIQUE (sheet_id, grade)
);
