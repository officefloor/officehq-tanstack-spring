-- Grades added to a sheet: beyond A, B and C, a sheet may have grades of its own, each a code of one
-- to three capital letters, listed after A, B and C in the order they were added.
-- Not dated: a sheet shown as of a date lists every grade it has now.
CREATE TABLE sheet_grade (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(3)   NOT NULL,
    CONSTRAINT sheet_grade_once UNIQUE (sheet_id, grade)
);

-- A grade is now up to three letters wherever one is kept.
ALTER TABLE person_grade ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
ALTER TABLE rate ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
ALTER TABLE retired_grade ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
ALTER TABLE sheet ALTER COLUMN default_grade SET DATA TYPE VARCHAR(3);
