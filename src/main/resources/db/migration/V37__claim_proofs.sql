-- How many proofs a claim has: raised by one at a time. A claim whose due is above the proof
-- threshold in force on its date is settled or approved only once it has at least one.
ALTER TABLE claim ADD COLUMN proofs INT NOT NULL DEFAULT 0;
