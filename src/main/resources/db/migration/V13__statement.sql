-- A statement taken of a person: their due-total at that moment (null when it was n/a) and the
-- sheet's today when it was taken. A person's statement count is their number of statements; the
-- last one (highest id) gives the stated total and the statement date.
CREATE TABLE statement (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id       VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    person_id      BIGINT         NOT NULL REFERENCES person (id),
    due_total      DECIMAL(17, 2),
    statement_date DATE           NOT NULL,
    taken_by       VARCHAR(255)   NOT NULL
);
CREATE INDEX statement_person ON statement (person_id, id);
CREATE INDEX statement_sheet ON statement (sheet_id, id);
-- A claim bound by its person's last statement: stated, and the figure it had then (null when
-- that was n/a). It shows and totals that figure until the next statement rebinds or unbinds it.
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due DECIMAL(17, 2);
