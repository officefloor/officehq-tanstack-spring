-- A retired person can be unretired: each past retirement is kept, from its from-date to the
-- sheet's today when they were unretired. A claim dated after the from and before the to of a past
-- retirement is refused as a claim after a retirement is.
CREATE TABLE person_retirement (
    person_id  BIGINT NOT NULL REFERENCES person (id),
    pos        INT    NOT NULL,
    from_date  DATE   NOT NULL,
    to_date    DATE   NOT NULL,
    retired_on DATE,
    PRIMARY KEY (person_id, pos)
);
