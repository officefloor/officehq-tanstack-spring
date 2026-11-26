-- A person's aliases: stored trimmed; unique (ignoring case) among the sheet's names and aliases.
CREATE TABLE person_alias (
    person_id BIGINT       NOT NULL REFERENCES person (id),
    alias     VARCHAR(200) NOT NULL,
    PRIMARY KEY (person_id, alias)
);
