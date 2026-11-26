-- The user a steward assigned a REVIEW claim to (none: unassigned). It stays once the claim is reviewed.
ALTER TABLE claim ADD COLUMN review_assigned VARCHAR(100);
