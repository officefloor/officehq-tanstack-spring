-- A proof has a kind, receipt or photo (receipt when none is chosen): the claim keeps how many of
-- its proofs are photos; the rest of its proofs count are receipts. A sheet's proof kinds (an
-- undated setting, key proof-kinds) lists the kinds a claim above its proof threshold needs.
ALTER TABLE claim ADD COLUMN photo_proofs INT DEFAULT 0 NOT NULL;
ALTER TABLE sheet ADD COLUMN proof_kinds VARCHAR(200);
