-- A proof has a kind, receipt or photo; the proofs a claim had before kinds were receipts.
ALTER TABLE claim ADD COLUMN proof_receipts INT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN proof_photos INT DEFAULT 0 NOT NULL;
UPDATE claim SET proof_receipts = proofs;
