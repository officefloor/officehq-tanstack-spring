-- A person's patrons: other people on the same sheet the person names, one at a time. A person
-- names a given patron at most once, and never themselves.
CREATE TABLE patron (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id  BIGINT       NOT NULL REFERENCES person (id),
    patron_id  BIGINT       NOT NULL REFERENCES person (id),
    CONSTRAINT patron_unique UNIQUE (person_id, patron_id),
    CONSTRAINT patron_not_self CHECK (person_id <> patron_id)
);
CREATE INDEX patron_sheet_idx ON patron (sheet_id, id);
