-- Grades added to a sheet beyond the three every sheet has (A, B and C): a code of one to three
-- capital letters, each at most once per sheet, listed in the order they were added.
CREATE TABLE grade_added (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(3)   NOT NULL,
    CONSTRAINT grade_added_once UNIQUE (sheet_id, grade)
);

-- A grade code may now be up to three letters wherever a grade is kept.
ALTER TABLE person_grade ALTER COLUMN grade VARCHAR(3) NOT NULL;
ALTER TABLE rate ALTER COLUMN grade VARCHAR(3) NOT NULL;
ALTER TABLE rate_change ALTER COLUMN grade VARCHAR(3) NOT NULL;
