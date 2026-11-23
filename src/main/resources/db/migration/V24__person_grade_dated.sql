-- A person's grade is dated. person.grade is the first grade the person was given, which applies
-- from the beginning of time; each later grade is kept here from its from-date. The grade in force
-- on a day is the one with the latest from-date on or before it, else person.grade.
CREATE TABLE person_grade (
    person_id BIGINT     NOT NULL REFERENCES person (id),
    from_date DATE       NOT NULL,
    grade     VARCHAR(1) NOT NULL,
    CONSTRAINT person_grade_unique UNIQUE (person_id, from_date)
);
