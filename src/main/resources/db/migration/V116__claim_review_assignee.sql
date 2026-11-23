-- The user a steward assigned a claim in REVIEW to; null when never assigned.
ALTER TABLE claim ADD COLUMN review_assignee VARCHAR(200);
