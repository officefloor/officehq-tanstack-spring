-- A person's snapshot lines: one per SNAPSHOT written for them when the sheet's today changes,
-- carrying the day being left and their due-total on it as shown (n/a where the grade has no rate).
CREATE TABLE person_snapshot_line (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id  BIGINT       NOT NULL,
    day_left   DATE         NOT NULL,
    due_total  VARCHAR(20)  NOT NULL
);
CREATE INDEX person_snapshot_line_sheet_idx ON person_snapshot_line (sheet_id);
CREATE INDEX person_snapshot_line_person_idx ON person_snapshot_line (person_id);
