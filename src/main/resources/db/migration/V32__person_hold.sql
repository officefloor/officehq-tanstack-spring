-- A person's holds are dated: each runs from its from-date to its to-date (none: open-ended), both
-- days included, and a person may have several over time. Only their OPEN (or PENDING) claims dated
-- within a hold, and not bound by a statement, are left out of the live totals. A person held
-- before keeps a hold from the beginning of time, so their figures stay as they were.
CREATE TABLE person_hold (
    person_id BIGINT  NOT NULL REFERENCES person (id),
    idx       INTEGER NOT NULL,
    from_date DATE    NOT NULL,
    to_date   DATE,
    CONSTRAINT person_hold_pk PRIMARY KEY (person_id, idx),
    CONSTRAINT person_hold_order CHECK (to_date IS NULL OR to_date >= from_date)
);
INSERT INTO person_hold (person_id, idx, from_date, to_date)
    SELECT id, 0, DATE '0001-01-01', NULL FROM person WHERE held;
ALTER TABLE person DROP COLUMN held;
