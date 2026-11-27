-- A clerk settling a claim whose due is above the clerk limit makes it PENDING a steward's approval:
-- approved it becomes SETTLED, rejected it goes back to OPEN. A PENDING claim may also be VOID.
ALTER TABLE claim DROP CONSTRAINT claim_status_known;
ALTER TABLE claim ADD CONSTRAINT claim_status_known
    CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'));
