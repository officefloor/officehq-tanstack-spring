-- A sheet's added grades: beyond A, B and C, each a code of one to three capital letters, at most
-- once per sheet, listed after A, B and C in the order added. Not dated: kept apart from the sheet and
-- referencing no sheet, as sheet_source is, so it is not part of the sheet's history (a grade once
-- added is a grade of the sheet on every date). A grade is therefore no longer limited
-- to A, B or C: the checks go and the grade columns take up to three letters.
CREATE TABLE grade_added (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_ref VARCHAR(100) NOT NULL,
    grade     VARCHAR(3)   NOT NULL,
    CONSTRAINT grade_added_unique UNIQUE (sheet_ref, grade)
);
ALTER TABLE rate DROP CONSTRAINT rate_grade;
ALTER TABLE person_grade DROP CONSTRAINT person_grade_grade;
ALTER TABLE rate ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
ALTER TABLE person_grade ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
ALTER TABLE rate_version ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
ALTER TABLE rate_log ALTER COLUMN grade SET DATA TYPE VARCHAR(3);
