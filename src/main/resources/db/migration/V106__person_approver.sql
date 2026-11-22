-- A person may have an approver: a user name who may approve or reject the person's PENDING claims
-- as a steward may (blank: none).
ALTER TABLE person ADD COLUMN approver VARCHAR(100);
