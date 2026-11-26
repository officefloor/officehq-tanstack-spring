-- Terms per grade: a grade's own terms in days (null: the grade uses the sheet's terms).
ALTER TABLE sheet ADD COLUMN terms_a INTEGER;
ALTER TABLE sheet ADD COLUMN terms_b INTEGER;
ALTER TABLE sheet ADD COLUMN terms_c INTEGER;
-- A claim's due-by is fixed when the claim is created: its date plus the terms of its person's grade
-- in force on its date. It does not move when the terms or the claim's date change later. Existing
-- claims take their date plus the sheet's terms, as they showed until now.
ALTER TABLE claim ADD COLUMN due_by DATE;
UPDATE claim SET due_by = DATEADD(DAY, (SELECT s.terms FROM sheet s WHERE s.id = claim.sheet_id), claim_date);
ALTER TABLE claim ALTER COLUMN due_by SET NOT NULL;
