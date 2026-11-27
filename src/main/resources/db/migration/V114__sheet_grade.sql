-- Grades added to a sheet beyond A, B and C: a code of one to three capital letters, in the order added.
CREATE TABLE sheet_grade (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(3)   NOT NULL,
    CONSTRAINT sheet_grade_once UNIQUE (sheet_id, grade)
);
-- A grade may now be up to three letters wherever one is kept.
ALTER TABLE person ALTER COLUMN grade VARCHAR(3) NOT NULL;
ALTER TABLE person_grade ALTER COLUMN grade VARCHAR(3) NOT NULL;
ALTER TABLE rate ALTER COLUMN grade VARCHAR(3) NOT NULL;
ALTER TABLE retired_grade ALTER COLUMN grade VARCHAR(3) NOT NULL;
ALTER TABLE sheet ALTER COLUMN default_grade VARCHAR(3);
