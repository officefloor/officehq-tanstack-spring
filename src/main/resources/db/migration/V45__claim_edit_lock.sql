-- The claim's edit lock: the user whose open editor holds it, and the sheet's today when they took
-- it. Held until the editor is saved or cancelled, or the sheet's today changes.
ALTER TABLE claim ADD COLUMN locked_by VARCHAR(255);
ALTER TABLE claim ADD COLUMN locked_on DATE;
