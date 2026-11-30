-- A claim whose due is above the review threshold in force on its date goes to REVIEW when opened
-- (no number yet), until a steward reviews it (OPEN, numbered then). The threshold is a dated
-- setting (key review-threshold) kept with the others in the dated settings.
ALTER TABLE claim DROP CONSTRAINT claim_status_check;
ALTER TABLE claim ADD CONSTRAINT claim_status_check
    CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'DELETED', 'REVIEW'));
