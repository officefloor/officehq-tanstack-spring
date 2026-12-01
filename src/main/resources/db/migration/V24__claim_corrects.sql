-- A correction (a claim with a negative amount) names the number of the SETTLED claim of the same
-- person it corrects; null for any other claim.
ALTER TABLE claim ADD COLUMN corrects BIGINT;
