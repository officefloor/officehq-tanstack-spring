-- A claim's due-by: fixed when the claim is created, from the terms of its person's grade (or the sheet's terms) then;
-- it does not move when the terms or the claim's date change later. Existing claims take their date plus the sheet's terms.
ALTER TABLE claim ADD COLUMN due_by DATE;
UPDATE claim SET due_by = DATEADD(DAY,
    COALESCE((SELECT CAST(s.setting_value AS INT) FROM sheet_setting s
              WHERE s.sheet_id = claim.sheet_id AND s.setting_key = 'terms'), 14),
    claim_date);
ALTER TABLE claim ALTER COLUMN due_by SET NOT NULL;
