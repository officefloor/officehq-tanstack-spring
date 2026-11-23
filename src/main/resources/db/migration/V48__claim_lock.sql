-- The user whose open editor locks a claim against everyone else's edit button; null when unlocked.
-- Released when the editor is saved or cancelled, or when the sheet's today changes.
ALTER TABLE claim ADD COLUMN locked_by VARCHAR(200);
