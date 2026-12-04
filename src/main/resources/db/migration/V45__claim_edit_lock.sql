-- Who has the claim's editor open: the claim is locked for every other user until that editor is
-- saved or cancelled, or the sheet's today changes; null when no one is editing it.
ALTER TABLE claim ADD COLUMN locked_by VARCHAR(100);
