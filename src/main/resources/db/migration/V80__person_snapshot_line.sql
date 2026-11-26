-- One line per SNAPSHOT written for a person: the day being left and their due-total then (as shown,
-- e.g. 'n/a'), in the order written.
CREATE TABLE person_snapshot_line (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(200) NOT NULL REFERENCES sheet (id),
    person_id    BIGINT       NOT NULL REFERENCES person (id),
    snapshot_day DATE         NOT NULL,
    due_total    VARCHAR(40)  NOT NULL
);
CREATE INDEX person_snapshot_line_sheet ON person_snapshot_line (sheet_id, id);
