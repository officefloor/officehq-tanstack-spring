-- A proof has a kind, receipt or photo (receipt when none is chosen). A claim's proofs count keeps
-- the total; photo_proofs how many of them are photos (the rest are receipts).
ALTER TABLE claim ADD COLUMN photo_proofs INT DEFAULT 0 NOT NULL;
-- The sheet's proof kinds (none: off; not dated): a comma separated list of kinds. While set, a claim
-- whose due is above its proof threshold needs at least one proof of each listed kind to be settled or approved.
ALTER TABLE sheet ADD COLUMN proof_kinds VARCHAR(100);
