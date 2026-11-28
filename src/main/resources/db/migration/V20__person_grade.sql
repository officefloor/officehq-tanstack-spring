-- A person's grade is dated: each recorded grade applies from its from-date (null: from the beginning of
-- time, the first grade the person was given) until the next one. The grade in force on a date is the
-- one with the latest from-date on or before it.
CREATE TABLE person_grade (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT     NOT NULL REFERENCES person (id),
    from_date DATE,
    grade     VARCHAR(1) NOT NULL CHECK (grade IN ('A', 'B', 'C'))
);
CREATE INDEX person_grade_person ON person_grade (person_id, from_date);

INSERT INTO person_grade (person_id, from_date, grade) SELECT id, NULL, grade FROM person;

ALTER TABLE person DROP COLUMN grade;
