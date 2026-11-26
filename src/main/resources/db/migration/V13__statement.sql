-- A statement taken for a person: their due-total at that moment (two decimals, or 'n/a'), how many
-- of their claims counted, and the sheet's today when it was taken.
CREATE TABLE statement (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(200) NOT NULL REFERENCES sheet (id),
    person_id  BIGINT       NOT NULL REFERENCES person (id),
    taken_on   DATE         NOT NULL,
    due_total  VARCHAR(20)  NOT NULL,
    claims     INT          NOT NULL
);
CREATE INDEX statement_sheet ON statement (sheet_id, id);
-- A claim bound by its person's last statement shows and totals the figure it had then (stated_due;
-- null when it had none, i.e. n/a) until the next statement rebinds or unbinds it.
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due DECIMAL(14, 2);
