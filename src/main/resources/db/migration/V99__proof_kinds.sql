-- A proof has a kind, receipt or photo: how many of a claim's proofs are photos (the rest are
-- receipts). The sheet's proof kinds (comma separated; null: none), not dated: while set, a claim
-- above the proof threshold needs a proof of each listed kind before it is settled or approved.
ALTER TABLE claim ADD COLUMN proof_photos INT NOT NULL DEFAULT 0;
ALTER TABLE sheet ADD COLUMN proof_kinds VARCHAR(200);
