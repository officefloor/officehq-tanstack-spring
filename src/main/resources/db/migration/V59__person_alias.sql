-- A person's aliases: other names they go by. Stored with surrounding spaces removed; alias_key is
-- the case-folded form they are compared on (as names are). An alias shares the names' uniqueness on
-- the sheet, which the service keeps (across both names and aliases).
CREATE TABLE person_alias (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    alias     VARCHAR(200) NOT NULL,
    alias_key VARCHAR(200) GENERATED ALWAYS AS (LOWER(alias))
);
CREATE INDEX person_alias_key ON person_alias (alias_key);
