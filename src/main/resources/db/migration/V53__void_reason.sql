-- The sheet's void reasons: each reason (trimmed) at most once per sheet; the id orders them by when
-- they were added. While a sheet has any, a claim is voided with one of them, kept on the claim.
CREATE TABLE void_reason (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),
    reason   VARCHAR(200) NOT NULL,
    CONSTRAINT void_reason_unique UNIQUE (sheet_id, reason)
);

-- The reason a claim was voided with (none: voided without one, or not voided).
ALTER TABLE claim ADD COLUMN void_reason VARCHAR(200);
