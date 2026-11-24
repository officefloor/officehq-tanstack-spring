-- A person's holds: each from its from-date to its to-date (both inclusive; no to-date: open-ended).
-- While a hold covers a claim's date, the person's OPEN (and PENDING) claims not bound by a statement
-- count in no live total. A person may have several holds over time.
CREATE TABLE person_hold (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE   NOT NULL,
    to_date   DATE
);
CREATE INDEX person_hold_person ON person_hold (person_id);
-- A person held before holds were dated is held from the beginning of time.
INSERT INTO person_hold (person_id, from_date) SELECT id, DATE '1900-01-01' FROM person WHERE held;
ALTER TABLE person DROP COLUMN held;
