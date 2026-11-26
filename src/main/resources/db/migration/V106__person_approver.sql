-- A person's approver: a user who may approve or reject their PENDING claims as a steward may; null when none.
ALTER TABLE person ADD COLUMN approver VARCHAR(100);
