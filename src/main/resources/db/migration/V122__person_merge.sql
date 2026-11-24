-- Each merge of a person into another, kept so the last merge into a person can be undone on the
-- sheet-today it was made: the merged person as they were, the claims that moved and the aliases
-- the other gained.
CREATE TABLE person_merge (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(200) NOT NULL,
    into_id       BIGINT       NOT NULL,
    from_id       BIGINT       NOT NULL,
    made_by       VARCHAR(200) NOT NULL,
    made_on       DATE         NOT NULL,
    claim_ids     CLOB,
    added_aliases CLOB,
    payload       CLOB         NOT NULL
);
CREATE INDEX person_merge_into ON person_merge (sheet_id, into_id, id);
