-- Who opened the claim: the signed-in name that moved it from DRAFT to OPEN. NULL while DRAFT
-- (and for a claim voided before it was ever opened). That user may not settle the claim.
ALTER TABLE claim ADD COLUMN opened_by VARCHAR(200);
