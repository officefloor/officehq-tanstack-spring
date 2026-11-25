-- A claim whose due is above the review threshold in force on its date goes to REVIEW when opened,
-- for a steward to review (it then becomes OPEN). Widens the claim status check.
ALTER TABLE claim DROP CONSTRAINT claim_status_check;
ALTER TABLE claim ADD CONSTRAINT claim_status_check
    CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'DELETED', 'REVIEW'));
