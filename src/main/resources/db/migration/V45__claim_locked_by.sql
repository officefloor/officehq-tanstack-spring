-- The user whose open editor holds the claim locked against other users' edits; none when unlocked.
ALTER TABLE claim ADD COLUMN locked_by VARCHAR(100);
