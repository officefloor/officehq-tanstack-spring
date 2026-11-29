-- A sheet's retired grades: each grade at most once. A retired grade cannot be chosen for a new person or in an edit;
-- people already on it keep it.
CREATE TABLE grade_retired (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(10)  NOT NULL,
    CONSTRAINT grade_retired_unique UNIQUE (sheet_id, grade)
);
