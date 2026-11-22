-- The number of proofs added to a claim; a claim whose due is above the proof threshold in force on
-- its date is not settled or approved while it has none.
ALTER TABLE claim ADD COLUMN proofs INT NOT NULL DEFAULT 0;
