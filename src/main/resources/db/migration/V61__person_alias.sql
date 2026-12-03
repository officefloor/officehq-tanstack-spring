-- A person's aliases: other names they go by. alias_key is the comparison form (as person.name_key);
-- an alias is held at most once on a sheet (and the service keeps it apart from every name).
CREATE TABLE person_alias (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    person_id BIGINT       NOT NULL REFERENCES person (id),
    alias     VARCHAR(200) NOT NULL,
    alias_key VARCHAR(200) NOT NULL,
    CONSTRAINT person_alias_sheet_key UNIQUE (sheet_id, alias_key)
);
CREATE INDEX person_alias_person ON person_alias (person_id);
