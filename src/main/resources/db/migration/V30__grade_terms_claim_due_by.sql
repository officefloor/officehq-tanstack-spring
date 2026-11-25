-- Terms per grade (none: the grade uses the sheet's terms), and each claim's due-by, fixed when the
-- claim is created from the terms of its person's grade in force on its date. Existing claims take
-- their date plus the sheet's terms (what they showed until now).
ALTER TABLE sheet ADD COLUMN terms_a INT CHECK (terms_a >= 0);
ALTER TABLE sheet ADD COLUMN terms_b INT CHECK (terms_b >= 0);
ALTER TABLE sheet ADD COLUMN terms_c INT CHECK (terms_c >= 0);
ALTER TABLE claim ADD COLUMN due_by DATE;
UPDATE claim c SET due_by = DATEADD(DAY, (SELECT s.terms FROM sheet s WHERE s.id = c.sheet_id), c.claim_date);
ALTER TABLE claim ALTER COLUMN due_by SET NOT NULL;
