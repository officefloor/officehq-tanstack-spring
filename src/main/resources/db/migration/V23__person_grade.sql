-- A person's grades, each from a from-date (none: from the beginning of time, the first grade the
-- person was given). The grade in force on a date is the one with the latest from-date on or before it.
CREATE TABLE person_grade (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT  NOT NULL REFERENCES person (id),
    grade     CHAR(1) NOT NULL CHECK (grade IN ('A', 'B', 'C')),
    from_date DATE,
    CONSTRAINT person_grade_unique UNIQUE (person_id, from_date)
);
INSERT INTO person_grade (person_id, grade, from_date) SELECT id, grade, NULL FROM person;
ALTER TABLE person DROP COLUMN grade;
