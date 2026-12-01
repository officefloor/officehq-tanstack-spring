-- A hold is dated: it applies from its from-date to its to-date (both inclusive; no to-date: open
-- ended), and a person may have several holds over time. Only a person's OPEN claims dated within
-- one of their holds, and not bound by a statement, count in no live total. A person held before
-- this change keeps a hold covering every date.
CREATE TABLE person_hold (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE   NOT NULL,
    to_date   DATE
);
CREATE INDEX person_hold_person ON person_hold (person_id, from_date);
INSERT INTO person_hold (person_id, from_date, to_date) SELECT id, DATE '0001-01-01', NULL FROM person WHERE held;
ALTER TABLE person DROP COLUMN held;
