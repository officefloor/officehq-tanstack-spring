-- The sheet's today on which a reminder was last written for the claim; none if never reminded.
ALTER TABLE claim ADD COLUMN reminded_on DATE;
