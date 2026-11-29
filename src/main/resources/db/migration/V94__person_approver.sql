-- A person's approver: a user name who may approve or reject the person's PENDING claims as a steward may (not the
-- claims they opened or last edited). Null: none.
ALTER TABLE person ADD COLUMN approver VARCHAR(200);
