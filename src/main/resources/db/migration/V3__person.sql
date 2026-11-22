-- The people kept on a sheet, listed in the order they were added (by id).
CREATE TABLE person (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200) NOT NULL,
    grade    VARCHAR(1)   NOT NULL,
    CONSTRAINT person_grade_check CHECK (grade IN ('A', 'B', 'C'))
);
CREATE INDEX person_sheet_idx ON person (sheet_id, id);
