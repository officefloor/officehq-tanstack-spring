-- A person's own terms may be dated: each row records the terms (days; none: their grade's, else the
-- sheet's) from its from-date. The person's terms column stays their terms from the beginning of time.
-- The terms in force on a date are those with the latest from-date on or before it, else that column.
CREATE TABLE person_terms (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    terms     INT,
    from_date DATE   NOT NULL,
    CONSTRAINT person_terms_unique UNIQUE (person_id, from_date)
);
