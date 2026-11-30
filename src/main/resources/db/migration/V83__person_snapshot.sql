-- A person's snapshot lines: one per SNAPSHOT written for them when the sheet's today changes, with the
-- day being left and their due-total on it (n/a when they have none), in the order they were written.
CREATE TABLE person_snapshot (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    person_id BIGINT       NOT NULL REFERENCES person (id),
    snapshot_day DATE       NOT NULL,
    due_total VARCHAR(40)  NOT NULL
);
CREATE INDEX person_snapshot_sheet ON person_snapshot (sheet_id);
CREATE INDEX person_snapshot_person ON person_snapshot (person_id);
CREATE TRIGGER person_snapshot_history AFTER INSERT, UPDATE, DELETE ON person_snapshot FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
