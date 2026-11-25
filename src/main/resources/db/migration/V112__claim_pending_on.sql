-- The sheet's today on which the claim last went to PENDING (its pending day); none if never.
ALTER TABLE claim ADD COLUMN pending_on DATE;
