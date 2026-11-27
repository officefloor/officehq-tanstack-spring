-- The user a steward assigned a REVIEW claim to (null: none). Kept when the claim leaves REVIEW.
ALTER TABLE claim ADD COLUMN review_assigned VARCHAR(200);
