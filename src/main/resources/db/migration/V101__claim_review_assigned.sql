-- The user name a steward assigned a REVIEW claim to (trimmed); null when never assigned. Kept once the claim leaves REVIEW.
ALTER TABLE claim ADD COLUMN review_assigned VARCHAR(200);
