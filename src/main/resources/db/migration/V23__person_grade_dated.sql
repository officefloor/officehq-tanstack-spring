-- A person's grade is dated: each grade recorded applies from its from-date until the next one
-- (the first grade a person was given has none: it applies from the beginning of time). A person
-- has at most one grade per from-date; recording it again replaces it.
CREATE TABLE person_grade (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT     NOT NULL REFERENCES person (id),
    from_date DATE,
    grade     VARCHAR(1) NOT NULL
);
CREATE INDEX person_grade_person ON person_grade (person_id, from_date);
INSERT INTO person_grade (person_id, from_date, grade) SELECT id, NULL, grade FROM person;
ALTER TABLE person DROP COLUMN grade;
