-- A person's grade is dated: person.grade is the first grade they were given, in force from the
-- beginning of time; each later grade recorded applies from its from-date (at most one per date).
CREATE TABLE person_grade (
    person_id BIGINT     NOT NULL REFERENCES person (id),
    from_date DATE       NOT NULL,
    grade     VARCHAR(1) NOT NULL,
    CONSTRAINT person_grade_pk PRIMARY KEY (person_id, from_date),
    CONSTRAINT person_grade_from_check CHECK (grade IN ('A', 'B', 'C'))
);
