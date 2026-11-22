-- A person's holds: each from a date and, optionally, to a date (inclusive). While a hold covers a
-- claim's date, that claim, if OPEN or PENDING and not bound by a statement, counts in no live total.
CREATE TABLE person_hold (
    person_id BIGINT NOT NULL REFERENCES person (id),
    pos       INT    NOT NULL,
    from_date DATE   NOT NULL,
    to_date   DATE,
    PRIMARY KEY (person_id, pos)
);
-- A person on hold before holds had dates was held over every date.
INSERT INTO person_hold (person_id, pos, from_date, to_date)
    SELECT id, 0, DATE '0001-01-01', NULL FROM person WHERE held = TRUE;
ALTER TABLE person DROP COLUMN held;
