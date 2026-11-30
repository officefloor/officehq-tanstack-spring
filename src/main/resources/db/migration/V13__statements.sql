-- A person's statements: each records the person's due-total when it was taken (null when n/a),
-- how many of their claims counted then, and the sheet's today then.
CREATE TABLE statement (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    person_id   BIGINT         NOT NULL REFERENCES person (id),
    due_total   DECIMAL(19, 2),
    claim_count INT            NOT NULL,
    taken_on    DATE           NOT NULL,
    taken_by    VARCHAR(200)   NOT NULL
);
CREATE INDEX statement_person ON statement (sheet_id, person_id, id);
-- A claim bound by its person's last statement: it shows and totals the figure it had then
-- (stated_due; null when that figure was n/a) instead of its live figure.
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due DECIMAL(19, 2);
