-- A person's holds: each from its from-date (null: from the beginning of time) to its to-date (null: open-ended),
-- both inclusive. A person may have several over time. Only their OPEN claims dated within a hold are left out of
-- the live totals (a claim bound by a statement still counts). A person held before keeps one open-ended hold.
CREATE TABLE person_hold (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    from_date DATE,
    to_date   DATE
);
CREATE INDEX person_hold_person ON person_hold (person_id, from_date);

INSERT INTO person_hold (person_id, from_date, to_date) SELECT id, NULL, NULL FROM person WHERE held;

ALTER TABLE person DROP COLUMN held;
