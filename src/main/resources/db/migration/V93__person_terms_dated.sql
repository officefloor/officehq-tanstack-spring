-- A person's own terms are dated. person.terms are the terms recorded from the beginning of time
-- (null: none); each later recording is kept here from its from-date, terms null meaning none (the
-- grade's, else the sheet's, terms apply). The terms in force on a day are those with the latest
-- from-date on or before it, else person.terms.
CREATE TABLE person_terms (
    person_id BIGINT  NOT NULL REFERENCES person (id),
    from_date DATE    NOT NULL,
    terms     INTEGER,
    CONSTRAINT person_terms_unique UNIQUE (person_id, from_date)
);
