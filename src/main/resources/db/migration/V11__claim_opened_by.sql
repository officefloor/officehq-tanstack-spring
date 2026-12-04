-- Who opened a claim (the signed-in name); null while DRAFT, or for a claim voided before it was opened.
-- The user who opened a claim may not settle it.
ALTER TABLE claim ADD COLUMN opened_by VARCHAR(100);
