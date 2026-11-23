-- A retired person can be unretired: the retirement is kept as a past retirement, from its
-- from-date to the day they were unretired, one per retirement in the order they ended. A claim
-- dated after the from-date and before the to-date of a past retirement is refused.
CREATE TABLE person_past_retirement (
    person_id BIGINT NOT NULL REFERENCES person (id),
    seq       INT    NOT NULL,
    from_date DATE   NOT NULL,
    to_date   DATE   NOT NULL,
    CONSTRAINT person_past_retirement_pk PRIMARY KEY (person_id, seq)
);
