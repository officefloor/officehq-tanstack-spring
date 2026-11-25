-- The user whose open editor locks the claim against everyone else's edits; none when unlocked.
ALTER TABLE claim ADD COLUMN locked_by VARCHAR(100);
