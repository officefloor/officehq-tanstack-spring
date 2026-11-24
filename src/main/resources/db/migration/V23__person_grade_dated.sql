-- A person's grade is dated: each grade they were given applies from its from-date until their next
-- later from-date. The first grade a person was given has no from-date: it applies from the
-- beginning of time. A person has at most one grade per from-date (including at most one with
-- none); recording a grade for a from-date they already have replaces it. from_key is the
-- from-date with the empty one folded to a fixed earliest date, so the uniqueness also holds for it.
CREATE TABLE person_grade (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT     NOT NULL REFERENCES person (id),
    grade     VARCHAR(1) NOT NULL,
    from_date DATE,
    from_key  DATE GENERATED ALWAYS AS (COALESCE(from_date, DATE '0001-01-01')),
    CONSTRAINT person_grade_grade CHECK (grade IN ('A', 'B', 'C')),
    CONSTRAINT person_grade_from UNIQUE (person_id, from_key)
);
INSERT INTO person_grade (person_id, grade, from_date) SELECT id, grade, NULL FROM person;
-- The grade now lives in person_grade only.
ALTER TABLE person DROP CONSTRAINT person_grade;
ALTER TABLE person DROP COLUMN grade;
