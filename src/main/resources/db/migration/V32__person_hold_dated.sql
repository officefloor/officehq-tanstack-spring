-- A hold is dated: from a from-date to an optional to-date (inclusive; none is open-ended), and a
-- person may have several holds over time. Only the person's open claims dated within a hold, and
-- not bound by a statement, are left out of the live totals. A person held before this change is
-- held from the start (a null from-date) with no end.
CREATE TABLE person_hold (
    person_id BIGINT NOT NULL REFERENCES person (id),
    seq       INT    NOT NULL,
    from_date DATE,
    to_date   DATE,
    CONSTRAINT person_hold_pk PRIMARY KEY (person_id, seq)
);
INSERT INTO person_hold (person_id, seq, from_date, to_date)
    SELECT id, 0, NULL, NULL FROM person WHERE held;
ALTER TABLE person DROP COLUMN held;
