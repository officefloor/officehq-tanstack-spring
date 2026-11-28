-- A merge of one person into another, kept so the steward who made it can undo it on the same
-- sheet-today: the merged person's own stored rows (person, grades, terms, holds, retirements,
-- aliases) as JSON, the claims that moved (id:list-rank, comma separated) and the ids of the alias
-- records the merge gave the person merged into (comma separated).
CREATE TABLE person_merge (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(100) NOT NULL,
    from_id     BIGINT       NOT NULL,
    into_id     BIGINT       NOT NULL,
    from_name   VARCHAR(200) NOT NULL,
    by_user     VARCHAR(100) NOT NULL,
    made_on     DATE         NOT NULL,
    undone      BOOLEAN      NOT NULL DEFAULT FALSE,
    person_rows CLOB         NOT NULL,
    claims      CLOB         NOT NULL,
    alias_ids   CLOB         NOT NULL
);
CREATE INDEX person_merge_into ON person_merge (sheet_id, into_id);
