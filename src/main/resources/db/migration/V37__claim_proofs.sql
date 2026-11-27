-- A claim's proofs count: raised by one at a time. A claim whose due is above the sheet's proof
-- threshold (a dated setting, in force on the claim's date) cannot be settled or approved with none.
ALTER TABLE claim ADD COLUMN proofs INT NOT NULL DEFAULT 0;
