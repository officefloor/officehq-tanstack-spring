-- Terms per grade: a grade with its own terms (days) uses them; a grade without uses the sheet's terms.
CREATE TABLE grade_terms (
    sheet_id VARCHAR(255) NOT NULL,
    grade VARCHAR(1) NOT NULL,
    terms_days INT NOT NULL CHECK (terms_days >= 0),
    PRIMARY KEY (sheet_id, grade)
);
-- A claim's due-by is fixed when the claim is created; claims already stored take their date plus
-- the sheet's terms as they stand now.
ALTER TABLE claim ADD COLUMN due_by DATE;
UPDATE claim c SET due_by = DATEADD(DAY, (SELECT s.terms_days FROM sheet s WHERE s.id = c.sheet_id), c.claim_date);
ALTER TABLE claim ALTER COLUMN due_by SET NOT NULL;
