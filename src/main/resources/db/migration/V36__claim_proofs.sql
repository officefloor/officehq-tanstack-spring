-- How many proofs a claim carries: raised by one at a time; a claim above the sheet's proof threshold
-- cannot be settled or approved while it has none.
ALTER TABLE claim ADD COLUMN proofs INTEGER NOT NULL DEFAULT 0;
