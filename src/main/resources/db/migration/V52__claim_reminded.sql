-- Reminded date: the sheet's today when a reminder was last written for the claim; null when never.
ALTER TABLE claim ADD COLUMN reminded_on DATE;
