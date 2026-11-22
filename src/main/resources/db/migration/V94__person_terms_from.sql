-- A person's own terms are dated: person.terms are those in force from the beginning of time (null:
-- none); each later record applies from its from-date (at most one per date). A record with no terms
-- means the person has none of their own from that date.
CREATE TABLE person_terms (
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE   NOT NULL,
    terms     INT,
    CONSTRAINT person_terms_pk PRIMARY KEY (person_id, from_date)
);
