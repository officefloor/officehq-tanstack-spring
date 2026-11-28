-- A sheet's void reasons: trimmed text, each on the sheet at most once. While a sheet has any, voiding one of its
-- claims needs one of them, kept on the claim.
CREATE TABLE void_reason (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200)  NOT NULL REFERENCES sheet (id),
    reason   VARCHAR(200)  NOT NULL,
    CONSTRAINT void_reason_unique UNIQUE (sheet_id, reason)
);

-- The reason a claim was voided with; null when none was given (or it is not VOID).
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(200);
