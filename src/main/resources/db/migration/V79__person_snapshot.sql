-- A person's snapshot lines: one per SNAPSHOT written for them when the sheet's today changed,
-- with the day being left and their due-total as it stood then (null: n/a).
CREATE TABLE person_snapshot (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT        NOT NULL REFERENCES person (id),
    day_left  DATE,
    due_total DECIMAL(19, 2)
);
CREATE INDEX person_snapshot_person ON person_snapshot (person_id);
