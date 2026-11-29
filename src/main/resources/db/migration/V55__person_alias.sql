-- A person's aliases: other names the person is found by. An alias shares the names' uniqueness on the sheet
-- (compared without regard to case); alias_key is the lower-cased alias the uniqueness among aliases is checked on.
CREATE TABLE person_alias (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    person_id BIGINT       NOT NULL REFERENCES person (id),
    alias     VARCHAR(200) NOT NULL,
    alias_key VARCHAR(200) GENERATED ALWAYS AS (LOWER(alias)),
    CONSTRAINT person_alias_sheet_unique UNIQUE (sheet_id, alias_key)
);
CREATE INDEX person_alias_person ON person_alias (person_id);
