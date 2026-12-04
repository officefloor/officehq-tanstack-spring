-- A hold runs over dates: from its from-date (NULL: from the beginning of time) to its to-date
-- (NULL: open-ended), inclusive. A person may have several holds over time; only their OPEN claims
-- dated within one (and not bound by a statement) are left out of the live totals. A person held
-- before holds were dated keeps a hold over all time.
CREATE TABLE person_hold (
    person_id BIGINT  NOT NULL REFERENCES person (id),
    position  INTEGER NOT NULL,
    from_date DATE,
    to_date   DATE,
    PRIMARY KEY (person_id, position)
);
INSERT INTO person_hold (person_id, position, from_date, to_date) SELECT id, 0, NULL, NULL FROM person WHERE held;
ALTER TABLE person DROP COLUMN held;
