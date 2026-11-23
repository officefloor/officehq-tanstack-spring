-- How many proofs a claim has been given (raised one at a time). A claim whose due is above the
-- sheet's proof threshold cannot be settled or approved while it has none.
ALTER TABLE claim ADD COLUMN proofs INT NOT NULL DEFAULT 0;
