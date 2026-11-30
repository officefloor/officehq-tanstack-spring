-- Dated grades: a person may have several grades, each from a date (null = from the beginning of
-- time; the first grade a person is given). The grade in force on a date is the one with the
-- latest from-date on or before it. Recording a grade from a from-date already held replaces it.
CREATE TABLE person_grade (
    person_id BIGINT     NOT NULL REFERENCES person (id),
    from_date DATE,
    grade     VARCHAR(1) NOT NULL
);
CREATE INDEX person_grade_person ON person_grade (person_id);
INSERT INTO person_grade (person_id, from_date, grade) SELECT id, NULL, grade FROM person;
ALTER TABLE person DROP COLUMN grade;
