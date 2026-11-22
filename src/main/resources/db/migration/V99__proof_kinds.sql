-- A proof has a kind, receipt or photo; a claim keeps a count per kind beside its total. Proofs
-- added before kinds were kept are receipts (the default kind).
ALTER TABLE claim ADD COLUMN proofs_receipt INT NOT NULL DEFAULT 0;
ALTER TABLE claim ADD COLUMN proofs_photo INT NOT NULL DEFAULT 0;
UPDATE claim SET proofs_receipt = proofs;
-- The proof kinds (blank: none), not dated: a comma separated list of kinds a claim above the proof
-- threshold needs at least one proof of each before it is settled or approved.
ALTER TABLE sheet ADD COLUMN proof_kinds VARCHAR(100);
