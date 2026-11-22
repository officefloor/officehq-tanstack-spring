-- A claim whose due is above the review threshold in force on its date (a dated setting,
-- key review-threshold; blank: none) goes to REVIEW when opened, until a steward reviews it (OPEN).
ALTER TABLE claim DROP CONSTRAINT claim_status_check;
ALTER TABLE claim ADD CONSTRAINT claim_status_check
    CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'DELETED', 'REVIEW'));
