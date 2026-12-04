-- A steward may assign a REVIEW claim to a user: the user it is assigned to, null when never assigned.
ALTER TABLE claim ADD COLUMN review_assignee VARCHAR(255);
