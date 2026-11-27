-- Who holds a claim's editor open (none: unlocked). Set when a user opens the claim's editor; cleared
-- when that editor is saved or cancelled, and for every claim on the sheet when its today changes.
ALTER TABLE claim ADD COLUMN locked_by VARCHAR(100);
