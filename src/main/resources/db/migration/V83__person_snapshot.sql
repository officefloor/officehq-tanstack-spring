-- One line per SNAPSHOT written for a person when the sheet's today changes: the day being left
-- and the person's due-total as it stood on it (as shown: two decimals, or n/a), oldest first.
CREATE TABLE person_snapshot (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id      VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id     BIGINT       NOT NULL,
    snapshot_day  DATE         NOT NULL,
    due_total     VARCHAR(50)  NOT NULL
);
CREATE INDEX person_snapshot_sheet ON person_snapshot (sheet_id);
CREATE INDEX person_snapshot_person ON person_snapshot (person_id);
