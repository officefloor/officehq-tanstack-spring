-- A DRAFT claim may be DELETED: it counts nowhere, and may be restored to a DRAFT on the sheet's
-- today it was deleted (by its status log).
ALTER TABLE claim DROP CONSTRAINT claim_status;
ALTER TABLE claim ADD CONSTRAINT claim_status CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'DELETED'));
