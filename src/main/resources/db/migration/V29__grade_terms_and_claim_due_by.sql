-- Terms set for one grade on a sheet; a grade without a row uses the sheet's terms.
CREATE TABLE grade_terms (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(10)  NOT NULL,
    terms    INT          NOT NULL,
    CONSTRAINT grade_terms_unique UNIQUE (sheet_id, grade)
);

-- A claim's due-by, fixed when the claim is created (its date plus the terms of its person's grade
-- in force on that date). Existing claims take their date plus the sheet's terms.
ALTER TABLE claim ADD COLUMN due_by DATE;
UPDATE claim c SET due_by = DATEADD(DAY, (SELECT s.terms FROM sheet s WHERE s.id = c.sheet_id), c.claim_date);
ALTER TABLE claim ALTER COLUMN due_by SET NOT NULL;
