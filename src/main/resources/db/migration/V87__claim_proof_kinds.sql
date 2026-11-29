-- A proof has a kind, receipt or photo: a claim keeps a count per kind beside its proofs total. Every proof added
-- before kinds existed was a receipt.
ALTER TABLE claim ADD COLUMN proofs_receipt INT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN proofs_photo INT DEFAULT 0 NOT NULL;
UPDATE claim SET proofs_receipt = proofs;
