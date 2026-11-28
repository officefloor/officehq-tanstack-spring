-- The user a steward assigned a REVIEW claim to (REVIEW_ASSIGNED written; none: not assigned). Kept as
-- it is when the claim leaves REVIEW.
ALTER TABLE claim ADD COLUMN review_assigned VARCHAR(100);
