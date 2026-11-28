-- A claim's external reference (trimmed, NULL: none) and its key (the reference lower-cased): a reference is used at
-- most once on a sheet, comparing without regard to case.
ALTER TABLE claim ADD COLUMN ext_ref VARCHAR(200);
ALTER TABLE claim ADD COLUMN ext_ref_key VARCHAR(200);
ALTER TABLE claim ADD CONSTRAINT claim_ext_ref_unique UNIQUE (sheet_id, ext_ref_key);
