-- The grades a sheet added to the standard ones (A, B and C): each a code of one to three capital letters, at most once
-- per sheet, listed in the order added.
CREATE TABLE sheet_grade (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(3)   NOT NULL,
    CONSTRAINT sheet_grade_unique UNIQUE (sheet_id, grade)
);
