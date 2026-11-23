-- A person's statements: each records the person's due-total at the moment it was taken (null when
-- it was n/a), the number of their claims that counted, and the sheet's today then.
CREATE TABLE statement (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200)   NOT NULL REFERENCES sheet (id),
    person_id   BIGINT         NOT NULL REFERENCES person (id),
    due_total   DECIMAL(14, 2),
    claim_count INT            NOT NULL,
    stated_on   DATE           NOT NULL,
    taken_by    VARCHAR(200)   NOT NULL
);
CREATE INDEX statement_person ON statement (sheet_id, person_id, id);

-- A claim bound by its person's last statement: it shows and totals stated_due (null: no figure)
-- whatever later rate or grade changes would make it, until the person's next statement.
ALTER TABLE claim ADD COLUMN stated BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE claim ADD COLUMN stated_due DECIMAL(14, 2);
