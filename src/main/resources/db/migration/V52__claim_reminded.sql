-- The last sheet-today a reminder was written for a claim; null when never reminded.
ALTER TABLE claim ADD COLUMN reminded_on DATE;
