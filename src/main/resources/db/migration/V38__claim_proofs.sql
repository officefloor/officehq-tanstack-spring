-- A claim's proofs count: raised by one at a time while it is DRAFT, OPEN or PENDING. A claim whose
-- due is above the sheet's proof threshold in force on its date cannot be settled or approved while
-- it is 0. The proof threshold itself is a dated setting (setting_value, key proof-threshold).
ALTER TABLE claim ADD COLUMN proofs INT DEFAULT 0 NOT NULL;
