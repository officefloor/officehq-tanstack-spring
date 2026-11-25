-- The last sheet-today on which a reminder was written for the claim; none when never reminded.
ALTER TABLE claim ADD COLUMN reminded DATE;
