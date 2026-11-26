-- Who opened the claim (moved it from DRAFT to OPEN); null while it has never been opened. The user
-- who opened a claim may not settle it.
ALTER TABLE claim ADD COLUMN opened_by VARCHAR(200);
