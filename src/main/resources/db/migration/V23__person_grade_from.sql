-- A person's grade is dated: person.grade is the first grade they were given, in force from the
-- beginning of time; each later grade is kept here, in force from its from-date until the next one.
CREATE TABLE person_grade (
    person_id BIGINT     NOT NULL REFERENCES person (id),
    from_date DATE       NOT NULL,
    grade     VARCHAR(1) NOT NULL,
    PRIMARY KEY (person_id, from_date)
);
