-- A merged person is kept, out of the list, so the merge can be undone: merged_into names the
-- person they were merged into (null for everyone on the list).
ALTER TABLE person ADD COLUMN merged_into BIGINT NULL;

-- Each merge of a person into another: who made it and on which sheet-today, the claims that came
-- from the merged person (id:listed before the merge, comma separated), the alias their name became
-- and their own aliases (ids, comma separated), and whether it has been undone.
CREATE TABLE person_merge (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    person_id     BIGINT        NOT NULL REFERENCES person (id),
    into_id       BIGINT        NOT NULL,
    made_by       VARCHAR(200)  NOT NULL,
    made_on       DATE          NULL,
    claims        VARCHAR(10000) NOT NULL,
    name_alias_id BIGINT        NULL,
    alias_ids     VARCHAR(10000) NOT NULL,
    undone        BOOLEAN       DEFAULT FALSE NOT NULL
);
CREATE INDEX person_merge_into ON person_merge (sheet_id, into_id, id);
