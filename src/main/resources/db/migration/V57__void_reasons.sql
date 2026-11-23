-- The sheet's void reasons: each trimmed text at most once per sheet. While a sheet has any, voiding
-- a claim needs one of them, kept on the claim.
CREATE TABLE void_reason (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL,
    reason VARCHAR(200) NOT NULL,
    CONSTRAINT void_reason_unique UNIQUE (sheet_id, reason)
);

-- The reason a claim was voided with; null when it was voided without one (or is not void).
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(200);
