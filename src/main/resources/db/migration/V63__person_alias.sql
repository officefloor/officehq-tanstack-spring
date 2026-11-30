-- A person's aliases: other names they are known by, each kept as entered (trimmed) and by the key
-- names are compared by (trimmed, lower-cased). No alias equals any name or alias on the sheet.
CREATE TABLE person_alias (
    person_id BIGINT       NOT NULL REFERENCES person (id),
    alias     VARCHAR(200) NOT NULL,
    alias_key VARCHAR(200) NOT NULL
);
CREATE INDEX person_alias_person ON person_alias (person_id);
CREATE INDEX person_alias_key ON person_alias (alias_key);
CREATE TRIGGER person_alias_history AFTER INSERT, UPDATE, DELETE ON person_alias FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
