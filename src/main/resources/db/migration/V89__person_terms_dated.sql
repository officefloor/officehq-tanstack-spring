-- A person's own terms can be dated: the terms on person stay the ones in force from the beginning
-- of time (null: none); each dated record gives the terms (null: none, which leaves the grade's or the
-- sheet's in force) from its from-date until the person's next later from-date. A person has at most
-- one record per from-date; recording terms for a from-date already recorded replaces them.
CREATE TABLE person_terms (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id) ON DELETE CASCADE,
    from_date DATE   NOT NULL,
    terms     INT,
    CONSTRAINT person_terms_value CHECK (terms IS NULL OR terms >= 0),
    CONSTRAINT person_terms_from UNIQUE (person_id, from_date)
);
