-- A person's own terms are dated. person.terms stays the terms recorded from the beginning of time
-- (null: none); each later one is kept here, in force from its from-date until the next one.
-- terms = -1 records that from that date they have none (their grade's or the sheet's apply).
-- A person has at most one terms per from-date; recording it again replaces it.
CREATE TABLE person_terms (
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE   NOT NULL,
    terms     INT    NOT NULL CHECK (terms >= -1),
    CONSTRAINT person_terms_once PRIMARY KEY (person_id, from_date)
);
