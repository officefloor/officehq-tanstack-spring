-- A sheet's retired grades: a retired grade can no longer be chosen for a person on the sheet.
CREATE TABLE retired_grade (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(1)   NOT NULL,
    CONSTRAINT retired_grade_once UNIQUE (sheet_id, grade)
);
