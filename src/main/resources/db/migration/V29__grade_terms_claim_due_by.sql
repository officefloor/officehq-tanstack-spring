-- Terms per grade: a grade with its own terms (days) uses them; one without (null) uses the sheet's terms.
ALTER TABLE sheet ADD COLUMN terms_days_a INTEGER;
ALTER TABLE sheet ADD COLUMN terms_days_b INTEGER;
ALTER TABLE sheet ADD COLUMN terms_days_c INTEGER;
-- A claim's due-by, fixed when the claim is created: its date plus the terms of its person's grade in
-- force on that date. Claims already held take their date plus the sheet's terms.
ALTER TABLE claim ADD COLUMN due_by DATE;
UPDATE claim c SET due_by = DATEADD('DAY', (SELECT s.terms_days FROM sheet s WHERE s.id = c.sheet_id), c.claim_date);
