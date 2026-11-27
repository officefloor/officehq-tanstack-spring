-- A claim bound by its person's statement: stated, and the due figure it had then (none: n/a).
-- While stated the claim shows and totals that figure, until the person's next statement rebinds
-- it (or leaves it unbound when it no longer counts).
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due DECIMAL(19, 2);

-- The statements taken of a person: their due-total at that moment (none: n/a), how many of their
-- claims counted, and the sheet's today when it was taken. Listed in the order taken (by id).
CREATE TABLE statement (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100)   NOT NULL REFERENCES sheet (id),
    person_id  BIGINT         NOT NULL REFERENCES person (id),
    due_total  DECIMAL(19, 2),
    claims     INT            NOT NULL,
    taken_on   DATE           NOT NULL
);
CREATE INDEX statement_sheet ON statement (sheet_id, person_id, id);
