-- The user a steward assigned the claim's review to (spaces around it removed); null when none.
-- Kept once the claim is reviewed.
ALTER TABLE claim ADD COLUMN review_assignee VARCHAR(100);
