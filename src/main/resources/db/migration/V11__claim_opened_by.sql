-- Who opened a claim: the user who moved it from DRAFT to OPEN. Null for a draft; voiding a claim
-- clears it (as it clears the number). The user who opened a claim cannot settle it.
ALTER TABLE claim ADD COLUMN opened_by VARCHAR(200);
