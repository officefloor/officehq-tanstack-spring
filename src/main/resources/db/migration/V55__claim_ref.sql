-- A claim's external reference, as typed (spaces around it removed), and its key (lower case) by
-- which a reference is used at most once on a sheet. Null for a claim with no reference.
ALTER TABLE claim ADD COLUMN ext_ref VARCHAR(120);
ALTER TABLE claim ADD COLUMN ref_key VARCHAR(120);
ALTER TABLE claim ADD CONSTRAINT claim_ref_unique UNIQUE (sheet_id, ref_key);
