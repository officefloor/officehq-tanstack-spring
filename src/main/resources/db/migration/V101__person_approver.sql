-- The user a person's PENDING claims may also be approved or rejected by, as a steward may (null: none).
ALTER TABLE person ADD COLUMN approver VARCHAR(200);
