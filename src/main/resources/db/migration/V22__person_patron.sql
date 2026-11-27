-- A person's patrons: other people on the same sheet the person has named, each at most once and
-- never the person themselves.
CREATE TABLE person_patron (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    patron_id BIGINT NOT NULL REFERENCES person (id),
    CONSTRAINT person_patron_unique UNIQUE (person_id, patron_id),
    CONSTRAINT person_patron_not_self CHECK (person_id <> patron_id)
);
