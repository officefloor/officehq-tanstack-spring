-- The grades retired on a sheet: each at most once. A retired grade cannot be chosen for a new person
-- or in an edit; people already on it keep it.
CREATE TABLE retired_grade (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(10)  NOT NULL,
    CONSTRAINT retired_grade_unique UNIQUE (sheet_id, grade)
);
