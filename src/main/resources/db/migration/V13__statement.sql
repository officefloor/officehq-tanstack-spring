-- A claim bound by its person's latest statement shows and totals the figure it had then
-- (stated_due; null when it was n/a), until the next statement rebinds or unbinds it.
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due DECIMAL(15, 2);

-- Each statement taken for a person: their due-total then (two decimals, or n/a), the sheet's
-- today when it was taken, and how many claims it bound.
CREATE TABLE statement (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id  BIGINT       NOT NULL REFERENCES person (id),
    due_total  VARCHAR(20)  NOT NULL,
    taken_on   DATE         NOT NULL,
    claims     INT          NOT NULL,
    taken_by   VARCHAR(100) NOT NULL
);
CREATE INDEX statement_person ON statement (sheet_id, person_id, id);
