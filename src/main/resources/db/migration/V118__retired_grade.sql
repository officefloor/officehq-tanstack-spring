-- The sheet's retired grades: a grade listed here may no longer be chosen for a person; those on
-- it keep it. A grade is retired on a sheet at most once.
CREATE TABLE retired_grade (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    grade     VARCHAR(10)  NOT NULL,
    CONSTRAINT retired_grade_unique UNIQUE (sheet_id, grade)
);
