-- A retired person can be unretired: the retirement is kept as a past one, from its from-date to the
-- day they were unretired, in the order they were unretired. No claim dated after its from-date and
-- before its to-date can be added to them (as with a claim after a retirement).
CREATE TABLE person_retirement (
    person_id BIGINT  NOT NULL REFERENCES person (id),
    idx       INTEGER NOT NULL,
    from_date DATE    NOT NULL,
    to_date   DATE    NOT NULL,
    CONSTRAINT person_retirement_pk PRIMARY KEY (person_id, idx)
);
