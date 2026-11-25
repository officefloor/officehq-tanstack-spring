-- A person's aliases: other names they go by. An alias shares the names' uniqueness on the sheet
-- (ignoring case and surrounding spaces; checked by the person service).
CREATE TABLE person_alias (
    person_id BIGINT       NOT NULL REFERENCES person (id),
    alias     VARCHAR(100) NOT NULL,
    CONSTRAINT person_alias_pk PRIMARY KEY (person_id, alias)
);
