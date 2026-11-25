-- A sheet's retired grades: each grade at most once per sheet. A retired grade cannot be chosen
-- for a person any more; people already on it keep it.
CREATE TABLE grade_retired (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(10)  NOT NULL,
    CONSTRAINT grade_retired_unique UNIQUE (sheet_id, grade)
);
