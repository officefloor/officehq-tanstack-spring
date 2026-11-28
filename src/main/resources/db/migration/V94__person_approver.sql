-- A person's approver: a user name who may approve or reject the person's PENDING claims as a
-- steward may (never their own opening or last edit). None: no approver.
ALTER TABLE person ADD COLUMN approver VARCHAR(100);
