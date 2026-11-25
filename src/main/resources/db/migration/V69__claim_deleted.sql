-- A DRAFT claim may be DELETED: it counts nowhere, and on the sheet-today it was deleted it may be
-- restored to DRAFT. Widens the status check V28 put on the claim table.
ALTER TABLE claim DROP CONSTRAINT claim_status_check;
ALTER TABLE claim ADD CONSTRAINT claim_status_check
    CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'DELETED'));
