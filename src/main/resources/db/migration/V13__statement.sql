-- A statement taken for a person: the sheet's today when it was taken, the person's due-total then
-- (NULL when it was n/a) and how many of their claims counted then. Listed oldest first (by id).
CREATE TABLE statement (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    person_id   BIGINT         NOT NULL REFERENCES person (id),
    taken_on    DATE           NOT NULL,
    due_total   NUMERIC(16, 2),
    claim_count INT            NOT NULL,
    taken_by    VARCHAR(200)   NOT NULL
);
CREATE INDEX statement_sheet ON statement (sheet_id, person_id, id);

-- A claim bound by its person's latest statement: it shows and totals the figure it had then
-- (stated_due; NULL when that figure was n/a) until the next statement rebinds or unbinds it.
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due NUMERIC(14, 2);
