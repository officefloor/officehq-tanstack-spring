-- A statement taken for a person: their due-total at that moment (NULL when it was n/a) and the
-- sheet's today when it was taken.
CREATE TABLE statement (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    person_id  BIGINT         NOT NULL REFERENCES person (id),
    due_total  DECIMAL(14, 2),
    stated_on  DATE           NOT NULL,
    taken_by   VARCHAR(100)   NOT NULL
);
CREATE INDEX statement_sheet_person ON statement (sheet_id, person_id);

-- A claim bound by its person's last statement shows and totals the figure it had then
-- (stated_due; NULL when it had none) instead of its live due. Not stated: live again.
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due DECIMAL(14, 2);
