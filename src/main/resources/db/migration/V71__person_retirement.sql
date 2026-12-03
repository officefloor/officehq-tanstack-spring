-- A person's past retirements: a retired person may be unretired, which ends the retirement on the
-- sheet's today. Each past retirement is kept from its from-date to the day it ended; a claim
-- dated after the from and before the to of one is refused as a claim after a retirement is.
CREATE TABLE person_retirement (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id    BIGINT NOT NULL REFERENCES person (id),
    from_date    DATE   NOT NULL,
    to_date      DATE   NOT NULL,
    retired_on   DATE,
    unretired_on DATE
);
CREATE INDEX person_retirement_person ON person_retirement (person_id, from_date);
