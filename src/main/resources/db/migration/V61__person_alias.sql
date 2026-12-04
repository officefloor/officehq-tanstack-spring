-- A person's aliases: other names the person goes by. Each is stored trimmed, with alias_key its
-- comparison form (trimmed, lower-cased), as a name's name_key. An alias shares the names'
-- uniqueness on the sheet (no alias equals any name or alias there), which the service enforces.
CREATE TABLE person_alias (
    person_id BIGINT       NOT NULL REFERENCES person (id),
    position  INT          NOT NULL,
    alias     VARCHAR(200) NOT NULL,
    alias_key VARCHAR(200) NOT NULL,
    PRIMARY KEY (person_id, position)
);
CREATE INDEX person_alias_key ON person_alias (alias_key);

CREATE TRIGGER journal_person_alias AFTER INSERT, UPDATE, DELETE ON person_alias FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
