-- One row per SNAPSHOT written for a person when the sheet's today changed: the day being left and the person's
-- due-total as it stood on it (a figure, or n/a). Kept by person id, so it goes with a transferred person.
CREATE TABLE person_snapshot (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL,
    person_id BIGINT NOT NULL,
    snap_day  DATE NOT NULL,
    due_total VARCHAR(40) NOT NULL
);
CREATE INDEX person_snapshot_person ON person_snapshot (person_id, id);
