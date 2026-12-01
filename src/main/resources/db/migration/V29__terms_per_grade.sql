-- Terms per grade (whole days; null: the sheet's terms), and each claim's due-by, fixed when the
-- claim is created. Existing claims keep the due-by they showed: their date plus the sheet's terms.
ALTER TABLE sheet ADD COLUMN terms_a_days INT;
ALTER TABLE sheet ADD COLUMN terms_b_days INT;
ALTER TABLE sheet ADD COLUMN terms_c_days INT;
ALTER TABLE claim ADD COLUMN due_by DATE;
UPDATE claim SET due_by = DATEADD('DAY', (SELECT s.terms_days FROM sheet s WHERE s.id = claim.sheet_id), claim_date);
ALTER TABLE claim ALTER COLUMN due_by SET NOT NULL;
