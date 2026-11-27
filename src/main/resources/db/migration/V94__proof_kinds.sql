-- Each proof has a kind, receipt or photo (receipt when none is chosen): a claim keeps a count per kind.
ALTER TABLE claim ADD COLUMN proofs_receipt INTEGER NOT NULL DEFAULT 0;
ALTER TABLE claim ADD COLUMN proofs_photo INTEGER NOT NULL DEFAULT 0;
UPDATE claim SET proofs_receipt = proofs;
-- The sheet's proof kinds (not dated): a comma separated list of kinds; while set, a claim above the
-- proof threshold needs at least one proof of each listed kind before it is settled or approved.
ALTER TABLE sheet ADD COLUMN proof_kinds VARCHAR(100);
