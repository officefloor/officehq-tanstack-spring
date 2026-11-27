-- A person's holds, each from a from-date to an optional to-date (none: open-ended); a person may have
-- several over time. Only their OPEN claims dated within a hold (and not bound by a statement) are left
-- out of the live totals. A person held before holds had dates is held from the beginning of time.
CREATE TABLE person_hold (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE,
    to_date   DATE
);
INSERT INTO person_hold (person_id, from_date, to_date) SELECT id, NULL, NULL FROM person WHERE held;
ALTER TABLE person DROP COLUMN held;
