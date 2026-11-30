-- A DRAFT claim may be DELETED: it counts nowhere, and can be restored to DRAFT on the sheet-today it was deleted.
ALTER TABLE claim DROP CONSTRAINT claim_status_check;
ALTER TABLE claim ADD CONSTRAINT claim_status_check
    CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'DELETED'));
