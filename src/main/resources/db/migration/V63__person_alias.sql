-- A person's aliases: other names the person is found by, stored trimmed. An alias shares the
-- names' uniqueness on its sheet (compared ignoring case), which the service enforces.
CREATE TABLE person_alias (
    person_id BIGINT NOT NULL REFERENCES person (id),
    alias VARCHAR(200) NOT NULL,
    CONSTRAINT person_alias_unique UNIQUE (person_id, alias)
);
