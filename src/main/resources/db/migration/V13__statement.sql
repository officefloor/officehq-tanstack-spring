-- A statement taken for a person: their due-total at that moment (null where it was n/a), how many
-- of their claims counted, and the sheet's today when it was taken. Listed in the order taken (by id).
CREATE TABLE statement (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    person_id    BIGINT         NOT NULL REFERENCES person (id),
    due_total    DECIMAL(14, 2),
    claim_count  INT            NOT NULL,
    taken_on     DATE           NOT NULL,
    taken_by     VARCHAR(100)   NOT NULL
);
CREATE INDEX statement_sheet_person_idx ON statement (sheet_id, person_id, id);

-- A claim bound by its person's last statement shows and totals the figure it had then (stated_due,
-- null where it had none) instead of its live due, until the next statement rebinds or frees it.
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due NUMERIC(14, 2);
