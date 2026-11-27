-- Who opened a claim: set when the claim is opened; none for a draft, cleared when the claim is
-- voided. The user who opened a claim cannot settle it (four eyes).
ALTER TABLE claim ADD COLUMN opened_by VARCHAR(100);
