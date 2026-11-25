-- A person's grade is dated. person.grade stays the first grade they were given, in force from the
-- beginning of time; each later grade is kept here, in force from its from-date until the next one.
-- A person has at most one grade per from-date; recording it again replaces it.
CREATE TABLE person_grade (
    person_id BIGINT     NOT NULL REFERENCES person (id),
    from_date DATE       NOT NULL,
    grade     VARCHAR(1) NOT NULL CHECK (grade IN ('A', 'B', 'C')),
    CONSTRAINT person_grade_once PRIMARY KEY (person_id, from_date)
);
