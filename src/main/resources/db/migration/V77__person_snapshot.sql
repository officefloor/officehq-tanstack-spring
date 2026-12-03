-- A person's snapshot lines: one per SNAPSHOT written for them as the sheet's today changes, with
-- the day being left and their due-total on it as shown (n/a when none).
CREATE TABLE person_snapshot (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT      NOT NULL REFERENCES person (id),
    left_day  DATE        NOT NULL,
    due_total VARCHAR(40) NOT NULL
);
CREATE INDEX person_snapshot_person ON person_snapshot (person_id, id);
