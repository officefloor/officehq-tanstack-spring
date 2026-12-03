-- A person's own terms can be dated: each recorded applies from its from-date until the next one
-- (terms null: none, the grade's or the sheet's apply). person.terms stays the terms from the
-- beginning of time. A person has at most one terms per from-date; recording it again replaces it.
CREATE TABLE person_terms (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE   NOT NULL,
    terms     INT
);
CREATE INDEX person_terms_person ON person_terms (person_id, from_date);
