-- A merge of one person into another, kept so the steward who made it may undo it on the same
-- sheet's today. The merged person's row is kept aside (on a sheet of its own) until then; the
-- claims that came from them are listed so they can go back. Removed when the merge is undone.
CREATE TABLE person_merge (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    into_id   BIGINT       NOT NULL,
    person_id BIGINT       NOT NULL,
    made_on   DATE         NOT NULL,
    made_by   VARCHAR(100) NOT NULL
);
CREATE INDEX person_merge_into ON person_merge (sheet_id, into_id, id);

CREATE TABLE person_merge_claim (
    merge_id BIGINT NOT NULL REFERENCES person_merge (id) ON DELETE CASCADE,
    claim_id BIGINT NOT NULL
);
