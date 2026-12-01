-- A merge of one person into another, kept so the steward who made it can undo it on the same
-- sheet-today: the merged person's own rows as they stood (person, grades, terms, holds, past
-- retirements and aliases), and the claims that moved with where each was listed.
CREATE TABLE person_merge (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200) NOT NULL,
    from_id     BIGINT       NOT NULL,
    into_id     BIGINT       NOT NULL,
    from_name   VARCHAR(200) NOT NULL,
    made_by     VARCHAR(200) NOT NULL,
    made_on     DATE         NOT NULL,
    undone      BOOLEAN      DEFAULT FALSE NOT NULL,
    person_rows BLOB         NOT NULL
);
CREATE INDEX person_merge_into ON person_merge (sheet_id, into_id, id);

CREATE TABLE person_merge_claim (
    merge_id   BIGINT NOT NULL REFERENCES person_merge (id),
    claim_id   BIGINT NOT NULL,
    list_order BIGINT
);
