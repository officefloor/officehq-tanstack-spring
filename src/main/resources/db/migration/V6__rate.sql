-- The sheet's rate for each grade: a percent with two decimals (0.00 or more). A grade with no
-- row has no rate. Setting a grade's rate again replaces it.
CREATE TABLE rate (
    sheet_id VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(1)    NOT NULL,
    rate     DECIMAL(7, 2) NOT NULL CHECK (rate >= 0),
    PRIMARY KEY (sheet_id, grade)
);
