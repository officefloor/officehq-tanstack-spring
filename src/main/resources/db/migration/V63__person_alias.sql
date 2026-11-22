-- A person's aliases: other names the person is found by. An alias is stored with its surrounding
-- spaces removed; alias_key is it as names are compared (lower-cased). No two aliases on a sheet
-- share a key, and the service keeps an alias from equalling any person's name on the sheet.
CREATE TABLE person_alias (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id  BIGINT       NOT NULL REFERENCES person (id),
    alias      VARCHAR(200) NOT NULL,
    alias_key  VARCHAR(200) NOT NULL,
    CONSTRAINT person_alias_sheet_key_uq UNIQUE (sheet_id, alias_key)
);
CREATE INDEX person_alias_person_idx ON person_alias (person_id);
