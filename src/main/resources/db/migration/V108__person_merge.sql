-- A merge of one person into another on a sheet, kept so the last merge into a person can be undone by the steward
-- who made it, on the same sheet-today. The merged person is not deleted: their row is parked on the sheet
-- '~merged' (never shown, never loaded through the screens) under a placeholder name, and is brought back on undo.
-- claim_ids: the claims that came from them (comma-separated); alias_ids: the alias rows the merge gave the other
-- person (comma-separated); aliases: the merged person's own aliases, one per line.
CREATE TABLE person_merge (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    into_id   BIGINT        NOT NULL,
    from_id   BIGINT        NOT NULL,
    from_name VARCHAR(200)  NOT NULL,
    by_user   VARCHAR(200)  NOT NULL,
    on_date   DATE          NOT NULL,
    claim_ids VARCHAR(100000) NOT NULL,
    alias_ids VARCHAR(100000) NOT NULL,
    aliases   VARCHAR(100000) NOT NULL
);
CREATE INDEX person_merge_into ON person_merge (sheet_id, into_id, id);
