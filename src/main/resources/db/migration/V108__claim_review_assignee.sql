-- The user a steward assigned the claim's review to; none if never assigned.
ALTER TABLE claim ADD COLUMN review_assignee VARCHAR(100);
