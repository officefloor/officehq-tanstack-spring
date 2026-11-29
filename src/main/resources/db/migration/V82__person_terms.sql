-- A person's own terms can be dated: each row records the terms (null: cleared, none) in force from its
-- from-date until the next one. The person's undated terms (person.terms) apply from the beginning of
-- time, before any dated ones.
CREATE TABLE person_terms (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE   NOT NULL,
    terms     INT
);
CREATE INDEX person_terms_person ON person_terms (person_id, from_date);

CREATE TABLE asof_person_terms (
    mark_id   BIGINT NOT NULL REFERENCES asof_mark (id),
    person_id BIGINT NOT NULL,
    from_date DATE   NOT NULL,
    terms     INT
);
CREATE INDEX asof_person_terms_mark ON asof_person_terms (mark_id, person_id);
