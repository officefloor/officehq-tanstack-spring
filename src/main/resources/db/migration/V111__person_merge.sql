-- Each merge of one person into another on a sheet, so the last merge into a person can be undone
-- on the sheet-today it was made by the steward who made it: who was merged into whom, by whom and
-- on which day, whether it has been undone, and the merged person as they were (their name, grades,
-- terms, aliases and the rest, the claims that came from them with their place in the list, and the
-- names the other was given), kept as JSON.
CREATE TABLE person_merge (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    from_id   BIGINT       NOT NULL,
    into_id   BIGINT       NOT NULL,
    merged_by VARCHAR(200) NOT NULL,
    merged_on DATE         NOT NULL,
    undone    BOOLEAN      DEFAULT FALSE NOT NULL,
    merged    CLOB         NOT NULL
);
CREATE INDEX person_merge_into ON person_merge (sheet_id, into_id, id);
