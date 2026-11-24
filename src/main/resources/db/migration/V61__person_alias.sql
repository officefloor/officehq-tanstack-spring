-- A person's aliases: other names they go by, stored trimmed. An alias shares the names' uniqueness
-- (compared without regard to case): alias_key is the lower-cased alias, unique on its sheet; the
-- check against people's names is kept by the server under the sheet's lock.
CREATE TABLE person_alias (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id BIGINT       NOT NULL REFERENCES person (id),
    alias     VARCHAR(200) NOT NULL,
    alias_key VARCHAR(200) GENERATED ALWAYS AS (LOWER(alias)),
    CONSTRAINT person_alias_unique UNIQUE (sheet_id, alias_key)
);
CREATE INDEX person_alias_person ON person_alias (person_id);
