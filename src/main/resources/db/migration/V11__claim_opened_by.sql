-- Who opened a claim (the signed-in user's name); null while a draft. The opener may not settle it.
ALTER TABLE claim ADD COLUMN opened_by VARCHAR(200);
