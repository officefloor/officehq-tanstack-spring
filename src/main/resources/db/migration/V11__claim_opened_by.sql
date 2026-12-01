-- The signed-in user who opened the claim; null for a claim never opened (and for claims opened
-- before this change, whose opener was not recorded). That user may not settle it.
ALTER TABLE claim ADD COLUMN opened_by VARCHAR(255);
