-- Each merge of a person into another, so the last one into a person can be undone on the same
-- sheet-today by the steward who made it. The merged person is kept, parked on a sheet of their own
-- (parked_sheet_id, an id no user can load), with their grades and terms, until the merge is undone.
-- claim_ids and alias_ids are the comma-separated ids of the claims and aliases that came from them;
-- name_alias_id is the alias their name became.
CREATE TABLE person_merge (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id        VARCHAR(100)     NOT NULL REFERENCES sheet (id),
    from_id         BIGINT           NOT NULL,
    into_id         BIGINT           NOT NULL,
    from_name       VARCHAR(200)     NOT NULL,
    merged_by       VARCHAR(100)     NOT NULL,
    merged_on       DATE             NOT NULL,
    parked_sheet_id VARCHAR(100)     NOT NULL,
    claim_ids       VARCHAR(1000000) DEFAULT '' NOT NULL,
    alias_ids       VARCHAR(1000000) DEFAULT '' NOT NULL,
    name_alias_id   BIGINT,
    undone          BOOLEAN          DEFAULT FALSE NOT NULL
);
CREATE INDEX person_merge_into ON person_merge (sheet_id, into_id, id);
