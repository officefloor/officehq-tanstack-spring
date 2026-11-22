-- Grades a sheet adds to the built-in A, B and C: a code of one to three capital letters, added
-- at most once per sheet. Grade columns widen to hold such codes; the check of A/B/C goes.
CREATE TABLE sheet_grade (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    grade     VARCHAR(3)   NOT NULL,
    CONSTRAINT sheet_grade_unique UNIQUE (sheet_id, grade)
);

ALTER TABLE person DROP CONSTRAINT person_grade_check;
ALTER TABLE person ALTER COLUMN grade VARCHAR(3);
ALTER TABLE person_grade DROP CONSTRAINT person_grade_from_check;
ALTER TABLE person_grade ALTER COLUMN grade VARCHAR(3);
ALTER TABLE rate DROP CONSTRAINT rate_grade_check;
ALTER TABLE rate ALTER COLUMN grade VARCHAR(3);
ALTER TABLE sheet ALTER COLUMN default_grade VARCHAR(3);
