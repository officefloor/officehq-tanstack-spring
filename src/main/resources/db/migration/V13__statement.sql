-- A statement taken for a person: their due-total at that moment (empty when it was n/a), how many
-- of their claims counted, and the sheet's today when it was taken. A person's statements are in
-- the order they were taken, which is the order of their ids.
CREATE TABLE statement (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id    BIGINT       NOT NULL REFERENCES person (id),
    taken_on     DATE         NOT NULL,
    due_total    DECIMAL(14, 2),
    claim_count  INT          NOT NULL,
    taken_by     VARCHAR(100) NOT NULL
);
CREATE INDEX statement_person ON statement (sheet_id, person_id, id);

-- A claim bound by its person's last statement shows and totals the figure it had then (stated_due;
-- empty when that figure was n/a) instead of its live due, until the next statement rebinds or
-- unbinds it.
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due DECIMAL(14, 2);
