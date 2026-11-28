-- A claim opened with a due above the review threshold in force on its date goes to REVIEW (no number
-- yet, counted nowhere): a steward's review makes it OPEN. A REVIEW claim may also be VOID.
ALTER TABLE claim DROP CONSTRAINT claim_status_known;
ALTER TABLE claim ADD CONSTRAINT claim_status_known
    CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'DELETED', 'REVIEW'));
