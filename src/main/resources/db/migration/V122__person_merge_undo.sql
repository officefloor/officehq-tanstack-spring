-- A person merged into another is kept (hidden from the sheet) so the merge can be undone: merged_into
-- names the person they were merged into; null for everyone on the sheet.
ALTER TABLE person ADD COLUMN merged_into BIGINT;

-- Each merge of a person into another on the same sheet, with what moved, so it can be undone.
CREATE TABLE person_merge (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(100) NOT NULL REFERENCES sheet (id),
    from_id       BIGINT       NOT NULL REFERENCES person (id),
    into_id       BIGINT       NOT NULL REFERENCES person (id),
    merged_by     VARCHAR(100) NOT NULL,
    merged_on     DATE         NOT NULL,
    name_alias_id BIGINT,
    undone        BOOLEAN      DEFAULT FALSE NOT NULL
);
CREATE INDEX person_merge_into_idx ON person_merge (sheet_id, into_id, id);

-- The claims a merge moved, each with the place it was listed at before.
CREATE TABLE person_merge_claim (
    merge_id BIGINT NOT NULL REFERENCES person_merge (id),
    claim_id BIGINT NOT NULL,
    listed   BIGINT,
    PRIMARY KEY (merge_id, claim_id)
);

-- The merged person's own aliases a merge moved to the other.
CREATE TABLE person_merge_alias (
    merge_id BIGINT NOT NULL REFERENCES person_merge (id),
    alias_id BIGINT NOT NULL,
    PRIMARY KEY (merge_id, alias_id)
);
